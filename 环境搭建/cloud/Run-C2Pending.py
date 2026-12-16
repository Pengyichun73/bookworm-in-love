import importlib.util, json, msvcrt, os, subprocess, time
from pathlib import Path
ROOT = Path(__file__).resolve().parents[2]
PRIVATE = ROOT / "frontend/.design/cloud-deployment/ai-complete-acceptance/c2"
C3 = ROOT / "frontend/.design/cloud-deployment/ai-complete-acceptance/c3"
PROPS = ROOT / "frontend/.design/cloud-deployment/docker-stack/service-ai.properties"
LATEST = PRIVATE / "c2-run-latest.json"
EVENTS = PRIVATE / "c2-run.jsonl"
STOP = PRIVATE / "c2-run.stop"
LOCK = PRIVATE / "c2-run.lock"
AI = "bookworm-local-service-ai-1"

def load_db():
    values = {}
    for line in PROPS.read_text(encoding="utf-8").splitlines():
        if not line or line.startswith("#") or "=" not in line: continue
        key, value = line.split("=", 1)
        values[key.strip()] = value.strip()
    url = values["spring.datasource.url"]
    return {"user": values["spring.datasource.username"], "password": values["spring.datasource.password"], "database": url.split("/", 3)[3].split("?", 1)[0]}

def mysql_query(sql):
    db = load_db()
    result = subprocess.run(["docker","run","--rm","--network","container:bookworm-local-ssh-tunnel-1","-e","MYSQL_PWD="+db["password"],"mysql:8.0","mysql","--protocol=TCP","-h127.0.0.1","-P13307","-u"+db["user"],"--batch","--raw","--skip-column-names",db["database"],"-e",sql], capture_output=True, text=True, encoding="utf-8", timeout=40)
    if result.returncode != 0: raise RuntimeError("mysql_query_failed")
    return [line.split("\t") for line in result.stdout.splitlines() if line]

def counts():
    return {state: int(count) for state, count in mysql_query("SELECT r.state, COUNT(*) FROM ai_kb_revision r JOIN ai_kb_source_state s ON s.desired_revision=r.id GROUP BY r.state")}

def management():
    spec = importlib.util.spec_from_file_location("ai_maintenance", ROOT / "环境搭建/cloud/Manage-AiKnowledge.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    module.SSH_CONTAINER = AI
    return module

def save(path, events, state, **fields):
    path.parent.mkdir(parents=True, exist_ok=True)
    snapshot = {"checkedAt": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()), "pid": os.getpid(), "state": state, **fields}
    temporary = path.with_suffix(".tmp")
    temporary.write_text(json.dumps(snapshot, ensure_ascii=False, indent=2), encoding="utf-8")
    temporary.replace(path)
    with events.open("a", encoding="utf-8") as handle:
        handle.write(json.dumps(snapshot, ensure_ascii=False) + "\n")

def run():
    PRIVATE.mkdir(parents=True, exist_ok=True)
    STOP.unlink(missing_ok=True)
    with LOCK.open("a+b") as lock:
        lock.seek(0, 2)
        if lock.tell() == 0:
            lock.write(b"0"); lock.flush()
        lock.seek(0)
        try: msvcrt.locking(lock.fileno(), msvcrt.LK_NBLCK, 1)
        except OSError: raise SystemExit("C2 runner already running")
        client = management()
        stats = {"batches": 0, "claimed": 0, "activated": 0, "failed": 0}
        idle = 0
        save(LATEST, EVENTS, "starting", mode="local_gpu_batch", **stats, queue={})
        while not STOP.exists():
            try:
                queue = counts()
                payload = client.request("/api/ai/kb/gpu-batch", "POST", timeout=180)
                data = payload.get("data") or {}
                claimed = int(data.get("claimed") or 0)
                stats["batches"] += 1
                stats["claimed"] += claimed
                stats["activated"] += int(data.get("activated") or 0)
                save(LATEST, EVENTS, "running", mode="local_gpu_batch", **stats, queue=queue, lastClaimed=claimed)
                if claimed == 0 and int(queue.get("pending", 0)) == 0 and int(queue.get("working", 0)) == 0:
                    idle += 1
                    if idle >= 2: break
                else:
                    idle = 0
            except Exception as failure:
                stats["failed"] += 1
                save(LATEST, EVENTS, "retrying", mode="local_gpu_batch", **stats, errorCategory=type(failure).__name__)
                time.sleep(5)
        if STOP.exists():
            save(LATEST, EVENTS, "stopped", mode="local_gpu_batch", **stats)
            return
        save(LATEST, EVENTS, "c2_complete", mode="local_gpu_batch", **stats, queue=counts())
        run_c3(client)

def run_c3(client):
    latest = C3 / "c3-run-latest.json"
    events = C3 / "c3-run.jsonl"
    after = 0
    stats = {"pages": 0, "revisions": 0, "chunks": 0, "failed": 0}
    save(latest, events, "starting", mode="bm25_active_projection", **stats, afterRevisionId=after)
    while not STOP.exists():
        try:
            payload = client.request("/api/ai/kb/bm25/project", "POST", {"afterRevisionId": after, "limit": 100}, timeout=180)
            data = payload.get("data") or {}
            processed = int(data.get("processedRevisions") or 0)
            stats["pages"] += 1
            stats["revisions"] += processed
            stats["chunks"] += int(data.get("indexedChunks") or 0)
            after = int(data.get("lastRevisionId") or after)
            save(latest, events, "running", mode="bm25_active_projection", **stats, afterRevisionId=after)
            if not data.get("hasMore"):
                save(latest, events, "complete", mode="bm25_active_projection", **stats, afterRevisionId=after)
                return
        except Exception as failure:
            stats["failed"] += 1
            save(latest, events, "retrying", mode="bm25_active_projection", **stats, afterRevisionId=after, errorCategory=type(failure).__name__)
            time.sleep(5)
    save(latest, events, "stopped", mode="bm25_active_projection", **stats, afterRevisionId=after)

if __name__ == "__main__":
    run()
