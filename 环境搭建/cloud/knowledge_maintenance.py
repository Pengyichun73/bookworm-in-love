import importlib.util
import json
import msvcrt
import os
import subprocess
import time
from contextlib import contextmanager
from pathlib import Path


ROOT = Path(__file__).resolve().parents[2]
PRIVATE = ROOT / "frontend/.design/cloud-deployment/ai-complete-acceptance"
PROPS = ROOT / "frontend/.design/cloud-deployment/docker-stack/service-ai.properties"
AI = "bookworm-local-service-ai-1"


def management():
    spec = importlib.util.spec_from_file_location("ai_maintenance", ROOT / "环境搭建/cloud/Manage-AiKnowledge.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    module.SSH_CONTAINER = AI
    return module


@contextmanager
def exclusive(path):
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("a+b") as handle:
        handle.seek(0, 2)
        if handle.tell() == 0:
            handle.write(b"0")
            handle.flush()
        handle.seek(0)
        msvcrt.locking(handle.fileno(), msvcrt.LK_NBLCK, 1)
        try:
            yield
        finally:
            handle.seek(0)
            msvcrt.locking(handle.fileno(), msvcrt.LK_UNLCK, 1)


def locked(path):
    try:
        with exclusive(path):
            return False
    except OSError:
        return True


def save(path, events, state, **fields):
    path.parent.mkdir(parents=True, exist_ok=True)
    snapshot = {"checkedAt": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
                "pid": os.getpid(), "state": state, **fields}
    temporary = path.with_suffix(".tmp")
    temporary.write_text(json.dumps(snapshot, ensure_ascii=False, indent=2), encoding="utf-8")
    temporary.replace(path)
    with events.open("a", encoding="utf-8") as handle:
        handle.write(json.dumps(snapshot, ensure_ascii=False) + "\n")


def wait(stop, seconds):
    deadline = time.monotonic() + seconds
    while not stop.exists() and time.monotonic() < deadline:
        time.sleep(min(1, max(0, deadline - time.monotonic())))


def mysql_query(sql):
    values = {}
    for line in PROPS.read_text(encoding="utf-8").splitlines():
        if line and not line.startswith("#") and "=" in line:
            key, value = line.split("=", 1)
            values[key.strip()] = value.strip()
    database = values["spring.datasource.url"].split("/", 3)[3].split("?", 1)[0]
    environment = os.environ.copy()
    environment["MYSQL_PWD"] = values["spring.datasource.password"]
    result = subprocess.run([
        "docker", "run", "--rm", "--pull", "never", "--network",
        "container:bookworm-local-ssh-tunnel-1", "-e", "MYSQL_PWD", "mysql:8.0",
        "mysql", "--protocol=TCP", "-h127.0.0.1", "-P13307",
        "-u" + values["spring.datasource.username"], "--batch", "--raw",
        "--skip-column-names", database, "-e", sql], env=environment,
        capture_output=True, text=True, encoding="utf-8", timeout=40)
    if result.returncode != 0:
        raise RuntimeError("mysql_query_failed")
    return [line.split("\t") for line in result.stdout.splitlines() if line]
