"""Run a template locally with the same Guard middleware used on the phone.
Usage: python tools/run_local.py <template> <port>"""
import importlib, os, sys, tempfile
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "engine" / "src"))
import uvicorn
from hosting import Guard
name, port = sys.argv[1], int(sys.argv[2])
src = ROOT / "templates" / name
os.environ.setdefault("PHONE_DB", str(Path(tempfile.mkdtemp()) / "data.sqlite"))
os.environ.setdefault("PHONE_PROJECT", name)
os.chdir(src); sys.path.insert(0, str(src))
app = importlib.import_module("main").app
uvicorn.run(Guard(app), host="127.0.0.1", port=port, http="h11", ws="none", log_level="warning")
