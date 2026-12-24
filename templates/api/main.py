import os
import sqlite3

from fastapi import FastAPI
from pydantic import BaseModel

app = FastAPI(title="Pocket Notes")


class Note(BaseModel):
    text: str


@app.get("/")
async def welcome():
    return {"message": os.getenv("APP_MESSAGE", "Hello from your phone!"),
            "project": os.environ["PHONE_PROJECT"], "docs": "/docs"}


@app.get("/notes")
def notes():
    with sqlite3.connect(os.environ["PHONE_DB"]) as db:
        db.execute("CREATE TABLE IF NOT EXISTS notes(text TEXT)")
        return [row[0] for row in db.execute("SELECT text FROM notes LIMIT 100")]


@app.post("/notes")
def add_note(note: Note):
    with sqlite3.connect(os.environ["PHONE_DB"]) as db:
        db.execute("CREATE TABLE IF NOT EXISTS notes(text TEXT)")
        db.execute("INSERT INTO notes VALUES (?)", (note.text,))
    return {"saved": True}
