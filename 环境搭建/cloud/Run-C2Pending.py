import json

from knowledge_maintenance import PRIVATE, exclusive, management, save, wait


DIRECTORY = PRIVATE / "c2"
C3 = PRIVATE / "c3"
LATEST = DIRECTORY / "c2-run-latest.json"
EVENTS = DIRECTORY / "c2-run.jsonl"
STOP = DIRECTORY / "c2-run.stop"
LOCK = DIRECTORY / "c2-run.lock"


def counts(client):
    rows = client.request("/api/ai/kb/maintenance")["data"]["desiredStates"]
    result = {}
    for row in rows:
        result[row["state"]] = result.get(row["state"], 0) + int(row["revisions"])
    return result


def run():
    with exclusive(LOCK):
        STOP.unlink(missing_ok=True)
        client = management()
        stats = {"batches": 0, "claimed": 0, "activated": 0, "failed": 0}
        idle = 0
        failures = 0
        save(LATEST, EVENTS, "starting", mode="local_gpu_batch", **stats, queue={})
        while not STOP.exists():
            try:
                status = client.request("/api/ai/kb/maintenance")["data"]
                ingestion = status["configuration"]["ingestion"]
                routing = client.request("/api/ai/kb/embedding-routing")["data"]
                if ingestion["enabled"] or ingestion["eventsEnabled"] or not ingestion["localBatchEnabled"] or routing["selected"] != "local":
                    save(LATEST, EVENTS, "blocked_configuration", mode="local_gpu_batch", **stats,
                         reason="requires_local_batch_only_window", ingestionEnabled=ingestion["enabled"],
                         eventsEnabled=ingestion["eventsEnabled"], localBatchEnabled=ingestion["localBatchEnabled"],
                         selectedEmbedding=routing["selected"])
                    return
                queue = counts(client)
                with exclusive(PRIVATE / "maintenance-operation.lock"):
                    payload = client.request("/api/ai/kb/gpu-batch", "POST", timeout=180)
                data = payload.get("data") or {}
                claimed = int(data.get("claimed") or 0)
                stats["batches"] += 1
                stats["claimed"] += claimed
                stats["activated"] += int(data.get("activated") or 0)
                save(LATEST, EVENTS, "running", mode="local_gpu_batch", **stats, queue=queue, lastClaimed=claimed)
                failures = 0
                if claimed == 0 and not queue.get("pending", 0) and not queue.get("working", 0):
                    idle += 1
                    if idle >= 2:
                        break
                else:
                    idle = 0
                if claimed == 0:
                    wait(STOP, 15)
            except Exception as failure:
                failures += 1
                stats["failed"] += 1
                save(LATEST, EVENTS, "failed" if failures >= 6 else "retrying", mode="local_gpu_batch",
                     **stats, errorCategory=type(failure).__name__, consecutiveFailures=failures)
                if failures >= 6:
                    return
                wait(STOP, min(120, 5 * 2 ** failures))
        if STOP.exists():
            save(LATEST, EVENTS, "stopped", mode="local_gpu_batch", **stats)
            return
        save(LATEST, EVENTS, "c2_complete", mode="local_gpu_batch", **stats, queue=counts(client))
        run_c3(client)


def run_c3(client):
    latest = C3 / "c3-run-latest.json"
    events = C3 / "c3-run.jsonl"
    after = 0
    stats = {"pages": 0, "revisions": 0, "chunks": 0, "failed": 0}
    if latest.exists():
        previous = json.loads(latest.read_text(encoding="utf-8"))
        if previous.get("mode") != "bm25_active_projection":
            raise RuntimeError("unexpected_c3_checkpoint")
        if previous.get("state") != "complete":
            after = int(previous["afterRevisionId"])
            if after < 0:
                raise RuntimeError("invalid_c3_cursor")
            stats.update({key: int(previous.get(key, 0)) for key in stats})
    save(latest, events, "starting", mode="bm25_active_projection", **stats, afterRevisionId=after)
    failures = 0
    while not STOP.exists():
        try:
            with exclusive(PRIVATE / "maintenance-operation.lock"):
                payload = client.request("/api/ai/kb/bm25/project", "POST", {"afterRevisionId": after, "limit": 100}, timeout=180)
            data = payload["data"]
            processed = int(data["processedRevisions"])
            next_id = int(data["lastRevisionId"] or after)
            if processed < 0 or next_id < after or (data["hasMore"] and next_id <= after):
                raise RuntimeError("c3_cursor_did_not_advance")
            stats["pages"] += 1
            stats["revisions"] += processed
            stats["chunks"] += int(data["indexedChunks"])
            after = next_id
            failures = 0
            save(latest, events, "running", mode="bm25_active_projection", **stats, afterRevisionId=after)
            if not data["hasMore"]:
                save(latest, events, "complete", mode="bm25_active_projection", **stats, afterRevisionId=after)
                return
        except Exception as failure:
            failures += 1
            stats["failed"] += 1
            save(latest, events, "failed" if failures >= 6 else "retrying", mode="bm25_active_projection", **stats,
                 afterRevisionId=after, errorCategory=type(failure).__name__, consecutiveFailures=failures)
            if failures >= 6:
                return
            wait(STOP, min(120, 5 * 2 ** failures))
    save(latest, events, "stopped", mode="bm25_active_projection", **stats, afterRevisionId=after)


if __name__ == "__main__":
    run()
