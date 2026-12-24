"""Bounded single-statement SQLite console for a project's managed database."""
import csv
import json
import os
import sqlite3
import time
import zipfile
from contextlib import closing
from pathlib import Path


def authorize(action, name, arg, db, trigger):
    if action in (sqlite3.SQLITE_ATTACH, sqlite3.SQLITE_DETACH, sqlite3.SQLITE_PRAGMA):
        return sqlite3.SQLITE_DENY
    if action == sqlite3.SQLITE_FUNCTION and arg == "load_extension":
        return sqlite3.SQLITE_DENY
    return sqlite3.SQLITE_OK


def console(folder, mode, text=""):
    root = Path(folder)
    backup = root / "snapshot.sqlite"
    with closing(sqlite3.connect(root / "data.sqlite", timeout=2)) as conn:
        conn.execute("PRAGMA journal_mode=WAL")
        if mode == "backup":
            tmp = root / "snapshot.tmp"
            with closing(sqlite3.connect(tmp)) as dest:
                conn.backup(dest)
            os.replace(tmp, backup)
            return "Private snapshot saved."
        if mode == "export_all":
            return export_all(conn, root)
        if mode == "restore":
            if not backup.is_file():
                raise ValueError("Create a snapshot first")
            with closing(sqlite3.connect(backup)) as source:
                source.backup(conn)
            return "Snapshot restored."
        deadline = time.monotonic() + 3
        conn.set_progress_handler(lambda: int(time.monotonic() > deadline), 1000)
        conn.setlimit(sqlite3.SQLITE_LIMIT_LENGTH, 262144)
        conn.set_authorizer(authorize)
        with conn:
            if mode == "import":
                with (root / "input.csv").open(encoding="utf-8-sig", newline="") as src:
                    reader = csv.reader(src)
                    columns = next(reader)
                    if not 1 <= len(columns) <= 100:
                        raise ValueError("CSV needs 1–100 columns")
                    names = ",".join('"' + c.replace('"', '""') + '" TEXT' for c in columns)
                    conn.execute(f"CREATE TABLE imported ({names})")
                    params = ",".join("?" for _ in columns)
                    conn.executemany(f"INSERT INTO imported VALUES ({params})", reader)
                return f"Added {conn.total_changes} rows to imported"
            if mode == "schema":
                text = "SELECT name, sql FROM sqlite_master WHERE type='table'"
            cursor = conn.execute(text)
            if not cursor.description:
                return f"OK · {conn.total_changes} rows changed"
            header = [col[0] for col in cursor.description]
            if mode == "export":
                with (root / "result.csv").open("w", encoding="utf-8", newline="") as dest:
                    writer = csv.writer(dest)
                    writer.writerow(header)
                    for row in cursor:
                        writer.writerow(row)
                        if dest.tell() > 8 * 1024 * 1024:
                            raise ValueError("CSV exceeds 8 MiB")
                return "CSV ready"
            lines = ["  |  ".join(header)]
            for i, row in enumerate(cursor):
                if i >= 100 or sum(map(len, lines)) > 32000:
                    lines.append("… result limited")
                    break
                lines.append("  |  ".join(json.dumps(v, default=str, ensure_ascii=False)[:400]
                                         for v in row))
            return "\n".join(lines)


EXPORT_LIMIT = 512 * 1024 * 1024


def _safe_name(name, used):
    base = "".join(c if c.isalnum() or c in "-_." else "_" for c in name)[:80] or "table"
    candidate, n = base, 2
    while candidate.lower() in used:
        candidate, n = f"{base}_{n}", n + 1
    used.add(candidate.lower())
    return candidate


class _Writer:
    """File-like adapter counting bytes so huge exports fail cleanly."""
    def __init__(self, stream):
        self.stream, self.size = stream, 0

    def write(self, text):
        self.size += len(text)
        if self.size > EXPORT_LIMIT:
            raise ValueError("Export exceeds 512 MiB")
        self.stream.write(text.encode("utf-8"))
        return len(text)


def export_all(conn, root):
    """Write export.zip with schema.sql, dump.sql, one CSV per table and manifest.json."""
    out, tmp = root / "export.zip", root / "export.zip.tmp"
    objects = conn.execute(
        "SELECT type, name, tbl_name, sql FROM sqlite_master "
        "WHERE sql IS NOT NULL AND name NOT LIKE 'sqlite_%' "
        "ORDER BY CASE type WHEN 'table' THEN 0 WHEN 'index' THEN 1 WHEN 'view' THEN 2 ELSE 3 END, name"
    ).fetchall()
    tables = [o[1] for o in objects if o[0] == "table"]
    manifest = {"format": "phone-to-any-server-export/1", "exported_at": int(time.time()),
                "project": os.environ.get("PHONE_PROJECT", root.name),
                "sqlite_version": sqlite3.sqlite_version, "tables": []}
    used = set()
    try:
        with zipfile.ZipFile(tmp, "w", zipfile.ZIP_DEFLATED, compresslevel=6) as z:
            z.writestr("schema.sql", "-- Schema export\n" + "".join(
                f"-- {kind}: {name}\n{sql};\n\n" for kind, name, _, sql in objects))
            for table in tables:
                quoted = '"' + table.replace('"', '""') + '"'
                cursor = conn.execute(f"SELECT * FROM {quoted}")
                header = [c[0] for c in cursor.description]
                fname = "tables/" + _safe_name(table, used) + ".csv"
                count = 0
                with z.open(fname, "w", force_zip64=True) as raw:
                    writer = csv.writer(_Writer(raw))
                    writer.writerow(header)
                    for row in cursor:
                        writer.writerow(["" if v is None else (v.hex() if isinstance(v, bytes) else v)
                                         for v in row])
                        count += 1
                manifest["tables"].append({"name": table, "file": fname, "columns": header, "rows": count})
            with z.open("dump.sql", "w", force_zip64=True) as raw:
                w = _Writer(raw)
                for line in conn.iterdump():
                    w.write(line + "\n")
            manifest["total_rows"] = sum(t["rows"] for t in manifest["tables"])
            z.writestr("manifest.json", json.dumps(manifest, indent=2, ensure_ascii=False))
            z.writestr("README.txt",
                       "schema.sql    - CREATE statements for tables, indexes, views, triggers\n"
                       "dump.sql      - full restorable dump: sqlite3 new.db < dump.sql\n"
                       "tables/*.csv  - every row of every table (BLOBs as hex, NULL as empty)\n"
                       "manifest.json - table list, columns and row counts\n")
        os.replace(tmp, out)
    finally:
        if tmp.exists():
            tmp.unlink()
    return f"Exported {len(tables)} tables, {manifest['total_rows']} rows"