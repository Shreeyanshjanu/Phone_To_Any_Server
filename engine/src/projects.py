"""Management helpers. Never import user modules during inspection."""
import ast
import json
import os
import re
import shutil
import stat
import tempfile
import tomllib
import zipfile
from importlib import metadata
from pathlib import Path

from packaging.requirements import Requirement
from packaging.utils import canonicalize_name

MAX_BYTES = 24 * 1024 * 1024
ALLOWED = {"fastapi", "starlette", "pydantic", "uvicorn", "anyio", "typing-extensions",
           "idna", "packaging", "sniffio", "click", "h11"}


def check_dependencies(root):
    declarations = []
    req = root / "requirements.txt"
    if req.is_file():
        declarations.extend(line.split("#", 1)[0].strip()
                            for line in req.read_text("utf-8").splitlines())
    config = root / "pyproject.toml"
    if config.is_file():
        spec = tomllib.loads(config.read_text("utf-8"))
        if "dependencies" in spec.get("tool", {}).get("poetry", {}):
            raise ValueError("Use [project].dependencies or requirements.txt")
        declarations.extend(spec.get("project", {}).get("dependencies", []))
    for line in filter(None, declarations):
        dep = Requirement(line)
        name = canonicalize_name(dep.name)
        if name not in ALLOWED or dep.url or dep.extras or dep.marker:
            raise ValueError(f"Unsupported dependency: {line}")
        version = metadata.version(name)
        if not dep.specifier.contains(version):
            raise ValueError(f"Project needs {line}. Bundled {name} is {version}")


def inspect_project(folder):
    root = Path(folder)
    check_dependencies(root)
    files = sorted(root.glob("*.py"), key=lambda p: (p.name != "main.py", p.name))
    for file in files:
        tree = ast.parse(file.read_text("utf-8-sig"), filename=file.name)
        for node in tree.body:
            if not isinstance(node, ast.Assign) or not isinstance(node.value, ast.Call):
                continue
            fun = node.value.func
            if getattr(fun, "id", getattr(fun, "attr", "")) == "FastAPI":
                if file.stem.isidentifier() and isinstance(node.targets[0], ast.Name):
                    return f"FastAPI|{file.name}:{node.targets[0].id}"
    if (root / "index.html").is_file():
        return "Static|index.html"
    if files and (len(files) == 1 or files[0].name == "main.py"):
        return "Python|" + files[0].name
    raise ValueError("Include index.html, main.py, or a top-level FastAPI app")


def extract(archive, target):
    with zipfile.ZipFile(archive) as z:
        members = z.infolist()
        if len(members) > 500 or sum(m.file_size for m in members) > MAX_BYTES:
            raise ValueError("ZIP exceeds 500 entries or 24 MiB expanded")
        remaining = MAX_BYTES
        for m in members:
            parts = m.filename.removesuffix("/").split("/")
            if ("\\" in m.filename or ":" in m.filename or len(parts) > 20
                    or any(part in {"", ".", ".."} for part in parts)
                    or stat.S_ISLNK(m.external_attr >> 16)):
                raise ValueError("Unsafe ZIP path or link")
            path = target.joinpath(*parts)
            if not path.resolve().is_relative_to(target.resolve()):
                raise ValueError("Outside project")
            if m.is_dir():
                path.mkdir(parents=True, exist_ok=True)
                continue
            path.parent.mkdir(parents=True, exist_ok=True)
            with z.open(m) as source, path.open("xb") as dest:
                while block := source.read(65536):
                    remaining -= len(block)
                    if remaining < 0:
                        raise ValueError("Expanded ZIP too large")
                    dest.write(block)


def import_file(source, extension, destination):
    dest = Path(destination)
    with tempfile.TemporaryDirectory(dir=dest.parent) as temp:
        root = Path(temp)
        if extension == "zip":
            extract(source, root)
            entries = list(root.iterdir())
            if len(entries) == 1 and entries[0].is_dir():
                root = entries[0]
        elif extension in {"py", "html"}:
            shutil.copyfile(source, root / ("main.py" if extension == "py" else "index.html"))
        else:
            raise ValueError("Select a ZIP, .py or .html file")
        description = inspect_project(root)
        if dest.exists():
            raise FileExistsError(dest)
        os.rename(root, dest)
        return description


def environment(text):
    result = {}
    for line in text.splitlines():
        if not line.strip():
            continue
        key, sep, value = line.partition("=")
        if not sep or not re.fullmatch("APP_[A-Z0-9_]+", key) or "\x00" in value:
            raise ValueError("Use APP_NAME=value, one per line")
        result[key] = value
    return json.dumps(result)
