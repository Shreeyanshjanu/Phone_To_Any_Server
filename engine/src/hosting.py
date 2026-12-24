"""One execution per OS process. The Android supervisor owns the process lifetime."""
import collections
import contextlib
import importlib
import json
import logging
import os
import runpy
import socket
import sys
import threading
import time
from pathlib import Path

import uvicorn
from starlette.responses import PlainTextResponse
from starlette.staticfiles import StaticFiles

LIMIT = 1024 * 1024


class Journal:
    def __init__(self, path, secrets):
        self.path = path
        self.secrets = sorted(filter(None, secrets), key=len, reverse=True)
        self.lock = threading.Lock()

    def write(self, text):
        if text.strip():
            with self.lock:
                if self.path.exists() and self.path.stat().st_size > 256 * 1024:
                    self.path.replace(self.path.with_suffix(".old"))
                for value in self.secrets:
                    text = text.replace(value, "[hidden]")
                with self.path.open("a", encoding="utf-8") as f:
                    f.write(time.strftime("%H:%M:%S ") + text.strip()[:2048] + "\n")
        return len(text)

    def flush(self):
        pass

    def isatty(self):
        return False


class Guard:
    """Per-worker request budget and a bounded body, including chunked requests."""
    def __init__(self, app, static=False):
        self.app = app
        self.static = static
        self.times = collections.deque()

    async def __call__(self, scope, receive, send):
        if scope["type"] != "http":
            return await self.app(scope, receive, send)
        path = scope["path"]
        if path == "/_phone/health":
            return await PlainTextResponse("ok")(scope, receive, send)
        now = time.monotonic()
        while self.times and self.times[0] < now - 1:
            self.times.popleft()
        if len(self.times) >= 60:
            return await PlainTextResponse("Busy", 429)(scope, receive, send)
        self.times.append(now)
        if self.static and any(p.startswith(".") or p == "__pycache__" or
                               p.lower().endswith((".py", ".db", ".sqlite", ".toml", ".pem"))
                               for p in path.replace("\\", "/").split("/")):
            return await PlainTextResponse("Missing", 404)(scope, receive, send)
        body = bytearray()
        while True:
            event = await receive()
            if event["type"] == "http.disconnect":
                return
            body.extend(event.get("body", b""))
            if len(body) > LIMIT:
                return await PlainTextResponse("Body too large", 413)(scope, receive, send)
            if not event.get("more_body"):
                break
        sent = False

        async def replay():
            nonlocal sent
            if sent:
                return await receive()
            sent = True
            return {"type": "http.request", "body": bytes(body), "more_body": False}

        async def report(event):
            if event["type"] == "http.response.start":
                print(f"{scope['method']} {path[:120]} · {event['status']}")
            await send(event)

        await self.app(scope, replay, report)


def run(folder, title, kind, entry, host, variables, ready):
    root = Path(folder).resolve()
    project = root / "src"
    env = json.loads(variables)
    os.environ.update(env, PHONE_DB=str(root / "data.sqlite"), PHONE_PROJECT=title)
    os.chdir(project)
    sys.path.insert(0, str(project))
    sys.dont_write_bytecode = True
    log = Journal(root / "server.log", env.values())
    sys.stdout = sys.stderr = log
    logging.basicConfig(level=logging.INFO, stream=log, force=True)
    print("Starting " + kind)
    try:
        if kind == "Python":
            ready(0)
            runpy.run_path(str(project / entry), run_name="__main__")
            return
        with socket.socket() as sock:
            sock.bind((host, 0))
            port = sock.getsockname()[1]
            os.environ["PORT"] = str(port)
            if kind == "Static":
                app = StaticFiles(directory=str(project), html=True)
            else:
                file, attribute = entry.split(":")
                app = getattr(importlib.import_module(Path(file).stem), attribute)
            config = uvicorn.Config(Guard(app, kind == "Static"), host=host, port=port,
                                    loop="asyncio", http="h11", ws="none", interface="asgi3",
                                    log_config=None, access_log=False, proxy_headers=False,
                                    limit_concurrency=32, timeout_keep_alive=5)
            server = uvicorn.Server(config)
            server.capture_signals = contextlib.nullcontext
            ready(port)
            server.run(sockets=[sock])
            if not server.started:
                raise RuntimeError("ASGI startup failed")
    except BaseException:
        logging.exception("Execution ended")
        raise


def launch(folder, title, kind, entry, host, variables):
    def ready(port):
        Path(folder, "port").write_text(str(port), encoding="ascii")
    run(folder, title, kind, entry, host, variables, ready)
