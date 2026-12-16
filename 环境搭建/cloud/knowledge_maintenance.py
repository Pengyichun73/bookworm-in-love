import importlib.util
import json
import msvcrt
import os
import time
from contextlib import contextmanager
from pathlib import Path


ROOT = Path(__file__).resolve().parents[2]
PRIVATE = ROOT / "frontend/.design/cloud-deployment/ai-complete-acceptance"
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


