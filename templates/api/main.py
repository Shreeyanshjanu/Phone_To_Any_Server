"""Pocket Notes: a small FastAPI + SQLite CRUD service running on your phone."""
import os
import sqlite3
import time
from contextlib import closing
from typing import List, Optional

from fastapi import FastAPI, HTTPException, Query, Response
from pydantic import BaseModel, Field, validator

app = FastAPI(title="Pocket Notes", version="1.1.0")


class NoteIn(BaseModel):
    text: str = Field(..., min_length=1, max_length=2000)
    pinned: bool = False

    @validator("text")
    def not_blank(cls, value):
        value = value.strip()
        if not value:
            raise ValueError("text must not be blank")
        return value


class NotePatch(BaseModel):
    text: Optional[str] = Field(None, min_length=1, max_length=2000)
    pinned: Optional[bool] = None

    @validator("text")
    def not_blank(cls, value):
        if value is not None:
            value = value.strip()
            if not value:
                raise ValueError("text must not be blank")
        return value


class Note(BaseModel):
    id: int
    text: str
    pinned: bool
    created_at: int
    updated_at: int


def db() -> sqlite3.Connection:
    conn = sqlite3.connect(os.environ.get("PHONE_DB", "data.sqlite"), timeout=5)
    conn.row_factory = sqlite3.Row
    conn.execute(
        "CREATE TABLE IF NOT EXISTS notes_v2(id INTEGER PRIMARY KEY AUTOINCREMENT,"
        " text TEXT NOT NULL, pinned INTEGER NOT NULL DEFAULT 0,"
        " created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)")
    return conn


def to_note(row) -> dict:
    return {"id": row["id"], "text": row["text"], "pinned": bool(row["pinned"]),
            "created_at": row["created_at"], "updated_at": row["updated_at"]}


def fetch(conn, note_id: int) -> dict:
    row = conn.execute("SELECT * FROM notes_v2 WHERE id = ?", (note_id,)).fetchone()
    if row is None:
        raise HTTPException(status_code=404, detail=f"Note {note_id} not found")
    return to_note(row)


@app.get("/")
async def welcome():
    return {"message": os.getenv("APP_MESSAGE", "Hello from your phone!"),
            "project": os.environ.get("PHONE_PROJECT", "Pocket Notes"), "docs": "/docs"}


@app.get("/notes", response_model=List[Note])
def list_notes(q: Optional[str] = Query(None, max_length=100),
               limit: int = Query(50, ge=1, le=200), offset: int = Query(0, ge=0)):
    sql, args = "SELECT * FROM notes_v2", []
    if q:
        sql += " WHERE text LIKE ? ESCAPE '\\'"
        args.append("%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%")
    sql += " ORDER BY pinned DESC, updated_at DESC, id DESC LIMIT ? OFFSET ?"
    with closing(db()) as conn:
        return [to_note(r) for r in conn.execute(sql, (*args, limit, offset))]


@app.post("/notes", response_model=Note, status_code=201)
def create_note(note: NoteIn):
    now = int(time.time())
    with closing(db()) as conn, conn:
        cur = conn.execute("INSERT INTO notes_v2(text, pinned, created_at, updated_at) VALUES (?,?,?,?)",
                           (note.text, int(note.pinned), now, now))
        return fetch(conn, cur.lastrowid)


@app.get("/notes/{note_id}", response_model=Note)
def get_note(note_id: int):
    with closing(db()) as conn:
        return fetch(conn, note_id)


@app.patch("/notes/{note_id}", response_model=Note)
def update_note(note_id: int, patch: NotePatch):
    changes = patch.dict(exclude_unset=True, exclude_none=True)
    if not changes:
        raise HTTPException(status_code=400, detail="Provide text and/or pinned")
    with closing(db()) as conn, conn:
        fetch(conn, note_id)
        if "pinned" in changes:
            changes["pinned"] = int(changes["pinned"])
        changes["updated_at"] = int(time.time())
        cols = ", ".join(f"{k} = ?" for k in changes)
        conn.execute(f"UPDATE notes_v2 SET {cols} WHERE id = ?", (*changes.values(), note_id))
        return fetch(conn, note_id)


@app.delete("/notes/{note_id}", status_code=204)
def delete_note(note_id: int):
    with closing(db()) as conn, conn:
        if conn.execute("DELETE FROM notes_v2 WHERE id = ?", (note_id,)).rowcount == 0:
            raise HTTPException(status_code=404, detail=f"Note {note_id} not found")
    return Response(status_code=204)
