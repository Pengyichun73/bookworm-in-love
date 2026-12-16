from knowledge_maintenance import PRIVATE, exclusive, management, save, wait


DIRECTORY = PRIVATE / "c1"
LATEST = DIRECTORY / "c1-run-latest.json"
EVENTS = DIRECTORY / "c1-run.jsonl"
STOP = DIRECTORY / "c1-run.stop"
LOCK = DIRECTORY / "c1-run.lock"


def run():
    with exclusive(LOCK):
        STOP.unlink(missing_ok=True)
        client = management()
        failures = 0
        observations = 0
        save(LATEST, EVENTS, "starting", mode="java_cleanup_observer", observations=observations)
        while not STOP.exists():
            try:
                status = client.request("/api/ai/kb/maintenance")["data"]
                pending = sum(int(row["revisions"]) for row in status["cleanup"]
                              if row["cleanup_state"] == "pending")
                done = sum(int(row["revisions"]) for row in status["cleanup"]
                           if row["cleanup_state"] == "done")
                observations += 1
                failures = 0
                save(LATEST, EVENTS, "observing_worker", mode="java_cleanup_observer",
                     observations=observations, pendingCleanup=pending, completedCleanup=done,
                     checkedAt=status["checkedAt"])
            except Exception as failure:
                failures += 1
                save(LATEST, EVENTS, "failed" if failures >= 6 else "retrying",
                     mode="java_cleanup_observer", observations=observations,
                     errorCategory=type(failure).__name__, consecutiveFailures=failures)
                if failures >= 6:
                    return
            wait(STOP, min(120, 30 * max(1, failures)))
        save(LATEST, EVENTS, "stopped", mode="java_cleanup_observer", observations=observations)


if __name__ == "__main__":
    run()
