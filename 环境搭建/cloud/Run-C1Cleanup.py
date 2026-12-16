import importlib.util, json, msvcrt, os, subprocess, time
from pathlib import Path
ROOT = Path(__file__).resolve().parents[2]
PRIVATE = ROOT / "frontend/.design/cloud-deployment/ai-complete-acceptance/c1"
PROPS = ROOT / "frontend/.design/cloud-deployment/docker-stack/service-ai.properties"
LATEST = PRIVATE / "c1-run-latest.json"
EVENTS = PRIVATE / "c1-run.jsonl"
STOP = PRIVATE / "c1-run.stop"
LOCK = PRIVATE / "c1-run.lock"

def load_db():
    values = {}
    for line in PROPS.read_text(encoding="utf-8").splitlines():
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, value = line.split("=", 1)
        values[key.strip()] = value.strip()
    url = values["spring.datasource.url"]
    return {"user": values["spring.datasource.username"], "password": values["spring.datasource.password"], "database": url.split("/", 3)[3].split("?", 1)[0]}

def mysql_query(sql):
    db = load_db()
    result = subprocess.run(["docker", "run", "--rm", "--network", "container:bookworm-local-ssh-tunnel-1", "-e", "MYSQL_PWD=" + db["password"], "mysql:8.0", "mysql", "--protocol=TCP", "-h127.0.0.1", "-P13307", "-u" + db["user"], "--batch", "--raw", "--skip-column-names", db["database"], "-e", sql], capture_output=True, text=True, encoding="utf-8", timeout=40)
    if result.returncode != 0:
        raise RuntimeError("mysql_query_failed")
    return [line.split("\t") for line in result.stdout.splitlines() if line]

def next_id():
    rows = mysql_query("SELECT r.id FROM ai_kb_revision r LEFT JOIN ai_kb_source_state s ON s.active_revision=r.id WHERE r.state IN ('retired','withdrawn') AND r.cleanup_state='pending' AND r.cleanup_after<=CURRENT_TIMESTAMP(6) AND s.active_revision IS NULL ORDER BY r.cleanup_after LIMIT 1")
    return int(rows[0][0]) if rows else None

def pending_count():
    rows = mysql_query("SELECT COUNT(*) FROM ai_kb_revision r LEFT JOIN ai_kb_source_state s ON s.active_revision=r.id WHERE r.state IN ('retired','withdrawn') AND r.cleanup_state='pending' AND r.cleanup_after<=CURRENT_TIMESTAMP(6) AND s.active_revision IS NULL")
    return int(rows[0][0]) if rows else 0

def c2_running():
    path = ROOT / "frontend/.design/cloud-deployment/ai-complete-acceptance/c2/c2-run.lock"
    if not path.exists():
        return False
    with path.open("a+b") as handle:
        handle.seek(0)
        try:
            msvcrt.locking(handle.fileno(), msvcrt.LK_NBLCK, 1)
            msvcrt.locking(handle.fileno(), msvcrt.LK_UNLCK, 1)
            return False
        except OSError:
            return True
def management():
    spec = importlib.util.spec_from_file_location("ai_maintenance", ROOT / "环境搭建/cloud/Manage-AiKnowledge.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module

def save(state, **fields):
    PRIVATE.mkdir(parents=True, exist_ok=True)
    snapshot = {"checkedAt": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()), "pid": os.getpid(), "state": state, "mode": "slow_hidden_cleanup", **fields}
    temporary = LATEST.with_suffix(".tmp")
    temporary.write_text(json.dumps(snapshot, ensure_ascii=False, indent=2), encoding="utf-8")
    temporary.replace(LATEST)
    with EVENTS.open("a", encoding="utf-8") as handle:
        handle.write(json.dumps(snapshot, ensure_ascii=False) + "\n")


def restore_ingestion_after_c3():
    marker = PRIVATE / "c1-ingestion-restored.json"
    if marker.exists() or c2_running():
        return False
    c3 = ROOT / "frontend/.design/cloud-deployment/ai-complete-acceptance/c3/c3-run-latest.json"
    if not c3.exists():
        return False
    state = json.loads(c3.read_text(encoding="utf-8")).get("state")
    if state != "complete":
        return False
    snapshots = sorted((ROOT / "frontend/.design/cloud-deployment/ai-complete-acceptance/c2").glob("service-ai.properties.before-gpu-*"))
    if not snapshots:
        return False
    current = PROPS.read_text(encoding="utf-8")
    if "ai.ingestion.enabled=false" not in current:
        return False
    PROPS.write_text(snapshots[-1].read_text(encoding="utf-8"), encoding="utf-8")
    copied = subprocess.run(["docker", "cp", str(PROPS), "bookworm-local-service-ai-1:/run/bookworm/application.properties"], timeout=30)
    restarted = subprocess.run(["docker", "restart", "bookworm-local-service-ai-1"], timeout=60)
    marker.write_text(json.dumps({"restoredAt": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()), "copied": copied.returncode, "restarted": restarted.returncode}, ensure_ascii=False), encoding="utf-8")
    return copied.returncode == 0 and restarted.returncode == 0

def run():
    PRIVATE.mkdir(parents=True, exist_ok=True)
    STOP.unlink(missing_ok=True)
    with LOCK.open("a+b") as lock:
        lock.seek(0, 2)
        if lock.tell() == 0:
            lock.write(b"0"); lock.flush()
        lock.seek(0)
        try:
            msvcrt.locking(lock.fileno(), msvcrt.LK_NBLCK, 1)
        except OSError:
            raise SystemExit("C1 runner already running")
        client = management()
        cleaned = 0
        skipped = 0
        failed = 0
        save("starting", cleaned=cleaned, skipped=skipped, failed=failed)
        while not STOP.exists():
            try:
                if restore_ingestion_after_c3():
                    save("ingestion_restored", cleaned=cleaned, skipped=skipped, failed=failed)
                    time.sleep(20)
                if c2_running():
                    save("deferred", cleaned=cleaned, skipped=skipped, failed=failed, reason="c2_or_c3_active")
                    time.sleep(60)
                    continue
                revision = next_id()
                if revision is None:
                    save("idle", cleaned=cleaned, skipped=skipped, failed=failed, eligible=0)
                    time.sleep(60)
                    continue
                payload = client.request(f"/api/ai/kb/revisions/{revision}/cleanup", "POST", timeout=60)
                ok = bool((payload.get("data") or {}).get("cleaned"))
                if ok:
                    cleaned += 1
                else:
                    skipped += 1
                save("running", cleaned=cleaned, skipped=skipped, failed=failed, revisionId=revision, cleanedNow=ok, eligible=pending_count())
            except Exception as failure:
                failed += 1
                save("retrying", cleaned=cleaned, skipped=skipped, failed=failed, errorCategory=type(failure).__name__)
            time.sleep(45)
        save("stopped", cleaned=cleaned, skipped=skipped, failed=failed)

if __name__ == "__main__":
    run()
