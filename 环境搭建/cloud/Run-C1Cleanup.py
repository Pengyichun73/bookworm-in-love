from knowledge_maintenance import PRIVATE, exclusive, locked, management, mysql_query, save, wait


DIRECTORY = PRIVATE / "c1"
LATEST = DIRECTORY / "c1-run-latest.json"
EVENTS = DIRECTORY / "c1-run.jsonl"
STOP = DIRECTORY / "c1-run.stop"
LOCK = DIRECTORY / "c1-run.lock"
ELIGIBLE = ("FROM ai_kb_revision r LEFT JOIN ai_kb_source_state s ON s.active_revision=r.id "
            "WHERE r.state IN ('retired','withdrawn') AND r.cleanup_state='pending' "
            "AND r.cleanup_after<=CURRENT_TIMESTAMP(6) AND s.active_revision IS NULL")


def run():
    with exclusive(LOCK):
        STOP.unlink(missing_ok=True)
        client = management()
        stats = {"cleaned": 0, "skipped": 0, "failed": 0}
        failures = 0
        save(LATEST, EVENTS, "starting", **stats)
        while not STOP.exists():
            try:
                if locked(PRIVATE / "c2/c2-run.lock"):
                    save(LATEST, EVENTS, "deferred", **stats, reason="c2_or_c3_active")
                    wait(STOP, 60)
                    continue
                status = client.request("/api/ai/kb/maintenance")["data"]
                if status["configuration"]["ingestion"]["enabled"]:
                    pending = sum(int(row["revisions"]) for row in status["cleanup"]
                                  if row["cleanup_state"] == "pending")
                    save(LATEST, EVENTS, "observing_worker", **stats, pendingCleanup=pending)
                    failures = 0
                    wait(STOP, 60)
                    continue
                with exclusive(PRIVATE / "maintenance-operation.lock"):
                    rows = mysql_query("SELECT r.id " + ELIGIBLE + " ORDER BY r.cleanup_after,r.id LIMIT 1")
                    if not rows:
                        save(LATEST, EVENTS, "idle", **stats, eligible=0)
                    else:
                        revision = int(rows[0][0])
                        payload = client.request(f"/api/ai/kb/revisions/{revision}/cleanup", "POST", timeout=60)
                        ok = bool((payload.get("data") or {}).get("cleaned"))
                        stats["cleaned" if ok else "skipped"] += 1
                        save(LATEST, EVENTS, "running", **stats, revisionId=revision, cleanedNow=ok)
                failures = 0
            except Exception as failure:
                failures += 1
                stats["failed"] += 1
                save(LATEST, EVENTS, "failed" if failures >= 6 else "retrying", **stats,
                     errorCategory=type(failure).__name__, consecutiveFailures=failures)
                if failures >= 6:
                    return
            wait(STOP, min(120, 45 * max(1, failures)))
        save(LATEST, EVENTS, "stopped", **stats)


if __name__ == "__main__":
    run()
