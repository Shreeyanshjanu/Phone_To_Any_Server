import hashlib
import hmac
import os
import re
import secrets
import sqlite3
import time
from contextlib import asynccontextmanager, closing
from pathlib import Path
from typing import Any, Dict, List, Optional

from fastapi import Depends, FastAPI, Header, HTTPException, Request, Response
from fastapi.responses import HTMLResponse
from pydantic import BaseModel

@asynccontextmanager
async def lifespan(_app):
    init_db()
    yield


app = FastAPI(title="Auth & Dynamic DB Portal", lifespan=lifespan)

BASE_DIR = Path(__file__).resolve().parent
INDEX_HTML = BASE_DIR / "static" / "index.html"
IDENTIFIER_RE = re.compile(r"^[A-Za-z_][A-Za-z0-9_]{0,47}$")
INTERNAL_TABLES = {"users", "sessions"}
SESSION_COOKIE = "portal_session"
SESSION_TTL = 7 * 24 * 3600


class AuthPayload(BaseModel):
    username: str
    password: str


class CreateTablePayload(BaseModel):
    name: str
    columns: List[str]


def get_db_path() -> str:
    return os.environ.get("PHONE_DB", str(BASE_DIR / "data.sqlite"))


def open_db() -> sqlite3.Connection:
    conn = sqlite3.connect(get_db_path(), timeout=5)
    conn.row_factory = sqlite3.Row
    return conn


def init_db() -> None:
    with closing(open_db()) as conn, conn:
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS users (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                username TEXT UNIQUE NOT NULL,
                password_hash TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """
        )
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS sessions (
                token_hash TEXT PRIMARY KEY,
                user_id INTEGER NOT NULL,
                created_at INTEGER NOT NULL,
                FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
            )
            """
        )


def hash_password(password: str, salt: Optional[bytes] = None) -> str:
    if salt is None:
        salt = os.urandom(16)
    digest = hashlib.pbkdf2_hmac("sha256", password.encode("utf-8"), salt, 120_000)
    return f"{salt.hex()}:{digest.hex()}"


def verify_password(password: str, stored: str) -> bool:
    try:
        salt_hex, digest_hex = stored.split(":", 1)
        expected = bytes.fromhex(digest_hex)
        actual = hashlib.pbkdf2_hmac(
            "sha256", password.encode("utf-8"), bytes.fromhex(salt_hex), 120_000
        )
        return hmac.compare_digest(actual, expected)
    except (ValueError, TypeError):
        return False


def hash_token(raw_token: str) -> str:
    return hashlib.sha256(raw_token.encode("utf-8")).hexdigest()


def validate_identifier(name: str, label: str = "identifier") -> str:
    cleaned = name.strip()
    if not IDENTIFIER_RE.match(cleaned):
        raise HTTPException(
            status_code=400,
            detail=f"Invalid {label}: '{cleaned}'. Use letters, numbers, and underscores only (must not start with a digit).",
        )
    if cleaned.lower().startswith("sqlite_") or cleaned.lower() in INTERNAL_TABLES:
        raise HTTPException(status_code=400, detail=f"Reserved {label}: '{cleaned}'")
    return cleaned


def quote_ident(name: str) -> str:
    return '"' + name.replace('"', '""') + '"'


def list_user_tables(conn: sqlite3.Connection) -> Dict[str, List[Dict[str, Any]]]:
    rows = conn.execute(
        "SELECT name FROM sqlite_master WHERE type='table' ORDER BY name"
    ).fetchall()
    result: Dict[str, List[Dict[str, Any]]] = {}
    for row in rows:
        table_name = row["name"]
        if table_name.lower() in INTERNAL_TABLES or table_name.lower().startswith("sqlite_"):
            continue
        info = conn.execute(f"PRAGMA table_info({quote_ident(table_name)})").fetchall()
        result[table_name] = [
            {
                "name": col["name"],
                "type": col["type"] or "TEXT",
                "pk": bool(col["pk"]),
            }
            for col in info
        ]
    return result


def get_table_columns(conn: sqlite3.Connection, table_name: str) -> List[str]:
    info = conn.execute(f"PRAGMA table_info({quote_ident(table_name)})").fetchall()
    if not info:
        raise HTTPException(status_code=404, detail=f"Table '{table_name}' not found")
    return [col["name"] for col in info]


def extract_token(request: Request, authorization: Optional[str]) -> Optional[str]:
    if authorization and authorization.lower().startswith("bearer "):
        return authorization[7:].strip()
    return request.cookies.get(SESSION_COOKIE)


def current_user(
    request: Request,
    authorization: Optional[str] = Header(default=None),
) -> Dict[str, Any]:
    token = extract_token(request, authorization)
    if not token:
        raise HTTPException(status_code=401, detail="Sign in required")
    token_hash = hash_token(token)
    with closing(open_db()) as conn:
        row = conn.execute(
            """
            SELECT u.id, u.username, u.created_at
            FROM sessions s
            JOIN users u ON u.id = s.user_id
            WHERE s.token_hash = ? AND s.created_at > ?
            """,
            (token_hash, int(time.time()) - SESSION_TTL),
        ).fetchone()
    if not row:
        raise HTTPException(status_code=401, detail="Invalid or expired session")
    return {"id": row["id"], "username": row["username"], "created_at": row["created_at"]}



@app.get("/", response_class=HTMLResponse)
def serve_home() -> HTMLResponse:
    return HTMLResponse(INDEX_HTML.read_text(encoding="utf-8"))


@app.get("/api/info")
def info() -> Dict[str, Any]:
    return {
        "project": os.environ.get("PHONE_PROJECT", "Auth & Dynamic DB Portal"),
        "docs": "/docs",
    }


@app.post("/api/auth/register")
def register(payload: AuthPayload, response: Response) -> Dict[str, Any]:
    init_db()
    username = payload.username.strip()
    password = payload.password
    if len(username) < 3 or len(username) > 40:
        raise HTTPException(status_code=400, detail="Username must be 3–40 characters")
    if len(password) < 8 or len(password) > 128:
        raise HTTPException(status_code=400, detail="Password must be 8-128 characters")

    pw_hash = hash_password(password)
    raw_token = secrets.token_urlsafe(32)
    now = int(time.time())
    with closing(open_db()) as conn, conn:
        try:
            cur = conn.execute(
                "INSERT INTO users(username, password_hash, created_at) VALUES (?, ?, ?)",
                (username, pw_hash, now),
            )
            user_id = cur.lastrowid
        except sqlite3.IntegrityError:
            raise HTTPException(status_code=409, detail="Username already exists")
        conn.execute(
            "INSERT INTO sessions(token_hash, user_id, created_at) VALUES (?, ?, ?)",
            (hash_token(raw_token), user_id, now),
        )

    response.set_cookie(
        key=SESSION_COOKIE,
        value=raw_token,
        httponly=True,
        samesite="lax",
        path="/",
        max_age=SESSION_TTL,
    )
    return {"user": {"id": user_id, "username": username}, "token": raw_token}


@app.post("/api/auth/login")
def login(payload: AuthPayload, response: Response) -> Dict[str, Any]:
    init_db()
    username = payload.username.strip()
    with closing(open_db()) as conn, conn:
        row = conn.execute(
            "SELECT id, username, password_hash FROM users WHERE username = ?",
            (username,),
        ).fetchone()
        if not row or not verify_password(payload.password, row["password_hash"]):
            raise HTTPException(status_code=401, detail="Invalid username or password")
        raw_token = secrets.token_urlsafe(32)
        conn.execute(
            "INSERT INTO sessions(token_hash, user_id, created_at) VALUES (?, ?, ?)",
            (hash_token(raw_token), row["id"], int(time.time())),
        )

    response.set_cookie(
        key=SESSION_COOKIE,
        value=raw_token,
        httponly=True,
        samesite="lax",
        path="/",
        max_age=SESSION_TTL,
    )
    return {"user": {"id": row["id"], "username": row["username"]}, "token": raw_token}


@app.post("/api/auth/logout")
def logout(
    request: Request,
    response: Response,
    authorization: Optional[str] = Header(default=None),
) -> Dict[str, bool]:
    token = extract_token(request, authorization)
    if token:
        with closing(open_db()) as conn, conn:
            conn.execute("DELETE FROM sessions WHERE token_hash = ?", (hash_token(token),))
    response.delete_cookie(key=SESSION_COOKIE, path="/")
    return {"logged_out": True}


@app.get("/api/auth/me")
def me(user: Dict[str, Any] = Depends(current_user)) -> Dict[str, Any]:
    return {"user": user}


@app.get("/api/tables")
def get_tables(_user: Dict[str, Any] = Depends(current_user)) -> Dict[str, Any]:
    with closing(open_db()) as conn:
        tables = list_user_tables(conn)
    return {"tables": tables}


@app.post("/api/tables")
def create_table(
    payload: CreateTablePayload,
    _user: Dict[str, Any] = Depends(current_user),
) -> Dict[str, Any]:
    table_name = validate_identifier(payload.name, "table name")
    seen = set()
    clean_cols: List[str] = []
    for raw_col in payload.columns:
        col = raw_col.strip()
        if not col:
            continue
        if not IDENTIFIER_RE.match(col):
            raise HTTPException(status_code=400, detail=f"Invalid column name: '{col}'")
        if col.lower() in seen:
            continue
        seen.add(col.lower())
        clean_cols.append(col)
    if not clean_cols:
        raise HTTPException(status_code=400, detail="Provide at least one column name")

    col_defs = ", ".join(f"{quote_ident(col)} TEXT" for col in clean_cols)
    with closing(open_db()) as conn, conn:
        conn.execute(f"CREATE TABLE IF NOT EXISTS {quote_ident(table_name)} ({col_defs})")
    return {"created": table_name, "columns": clean_cols}


@app.get("/api/tables/{table_name}")
def read_rows(
    table_name: str,
    limit: int = 100,
    offset: int = 0,
    _user: Dict[str, Any] = Depends(current_user),
) -> Dict[str, Any]:
    safe_table = validate_identifier(table_name, "table name")
    limit = max(1, min(limit, 500))
    offset = max(0, offset)
    with closing(open_db()) as conn:
        columns = get_table_columns(conn, safe_table)
        quoted = quote_ident(safe_table)
        try:
            cursor = conn.execute(
                f"SELECT rowid AS _rowid_, * FROM {quoted} LIMIT ? OFFSET ?",
                (limit, offset),
            )
            has_rowid = True
        except sqlite3.OperationalError:
            cursor = conn.execute(f"SELECT * FROM {quoted} LIMIT ? OFFSET ?", (limit, offset))
            has_rowid = False
        rows = [dict(row) for row in cursor.fetchall()]
    return {"table": safe_table, "columns": columns, "has_rowid": has_rowid, "rows": rows}


@app.post("/api/tables/{table_name}")
def insert_row(
    table_name: str,
    data: Dict[str, Any],
    _user: Dict[str, Any] = Depends(current_user),
) -> Dict[str, Any]:
    safe_table = validate_identifier(table_name, "table name")
    with closing(open_db()) as conn, conn:
        valid_cols = get_table_columns(conn, safe_table)
        valid_map = {col.lower(): col for col in valid_cols}
        cols: List[str] = []
        values: List[Any] = []
        for key, value in data.items():
            matched = valid_map.get(str(key).lower())
            if matched is None:
                raise HTTPException(
                    status_code=400,
                    detail=f"Unknown column '{key}'. Valid columns: {valid_cols}",
                )
            cols.append(matched)
            values.append(value if value is None or isinstance(value, (int, float, str)) else str(value))
        if not cols:
            raise HTTPException(status_code=400, detail="Provide at least one column value")
        col_sql = ", ".join(quote_ident(col) for col in cols)
        placeholders = ", ".join("?" for _ in cols)
        cur = conn.execute(
            f"INSERT INTO {quote_ident(safe_table)} ({col_sql}) VALUES ({placeholders})",
            values,
        )
        rowid = cur.lastrowid
    return {"inserted": True, "table": safe_table, "rowid": rowid}


@app.delete("/api/tables/{table_name}/{rowid}")
def delete_row(
    table_name: str,
    rowid: int,
    _user: Dict[str, Any] = Depends(current_user),
) -> Dict[str, Any]:
    safe_table = validate_identifier(table_name, "table name")
    with closing(open_db()) as conn, conn:
        get_table_columns(conn, safe_table)
        cur = conn.execute(
            f"DELETE FROM {quote_ident(safe_table)} WHERE rowid = ?", (rowid,)
        )
        if cur.rowcount == 0:
            raise HTTPException(status_code=404, detail="Row not found")
    return {"deleted": True, "table": safe_table, "rowid": rowid}
