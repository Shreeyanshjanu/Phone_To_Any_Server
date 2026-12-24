"""Bounded single-statement SQLite console for a project's managed database."""
import csv
import json
import os
import sqlite3
import time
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
