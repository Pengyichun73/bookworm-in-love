import argparse
import importlib.util
import json
import msvcrt
import os
import subprocess
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
PRIVATE = ROOT / 'frontend/.design/cloud-deployment/ai-complete-acceptance/c2'
AI_CONTAINER = 'bookworm-local-service-ai-1'
LATEST = PRIVATE / 'c2-latest.json'
STOP = PRIVATE / 'stop.request'

def management_client():
    result = subprocess.run(['docker', 'inspect', AI_CONTAINER], capture_output=True, text=True,
                            encoding='utf-8', timeout=15, check=True)
    container = json.loads(result.stdout)[0]
    labels = container['Config'].get('Labels') or {}
    if (labels.get('com.docker.compose.project') != 'bookworm-local'
            or labels.get('com.docker.compose.service') != 'service-ai'
            or not container['State']['Running']):
        raise RuntimeError('Unexpected or stopped project container')
    spec = importlib.util.spec_from_file_location('c2_maintenance', ROOT / '环境搭建/cloud/Manage-AiKnowledge.py')
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    module.SSH_CONTAINER = AI_CONTAINER
    return module

def summarize(status):
    rows = status.get('desiredStates')
    ingestion = status['configuration']['ingestion']
    if not isinstance(rows, list):
        raise ValueError('Maintenance queue schema unavailable')
    counts = dict.fromkeys(('pending', 'working', 'dead', 'active'), 0)
    by_kind = {}
    for row in rows:
        kind, state = str(row['source_kind']), str(row['state'])
        count = int(row['revisions'])
        if count < 0:
            raise ValueError('Invalid maintenance count')
        group = by_kind.setdefault(kind, {})
        group[state] = group.get(state, 0) + count
        if state in counts:
            counts[state] += count
    return {
        'serviceCheckedAt': status['checkedAt'],
        'ingestionEnabled': ingestion['enabled'],
        'localBatchEnabled': ingestion['localBatchEnabled'],
        'jobsPerRun': ingestion['jobsPerRun'],
        **counts,
        'byKind': by_kind,
    }

def save(state, **fields):
    snapshot = {
        'checkedAt': time.strftime('%Y-%m-%dT%H:%M:%SZ', time.gmtime()),
        'pid': os.getpid(), 'state': state,
        'mode': 'observe_existing_worker', 'modelRequestsByScript': 0,
        **fields,
    }
    temporary = LATEST.with_suffix('.tmp')
    temporary.write_text(json.dumps(snapshot, ensure_ascii=False, indent=2), encoding='utf-8')
    temporary.replace(LATEST)
    with (PRIVATE / 'c2-watch.jsonl').open('a', encoding='utf-8') as handle:
        handle.write(json.dumps(snapshot, ensure_ascii=False) + '\n')
    return snapshot

def watch(args):
    with (PRIVATE / 'c2-watch.lock').open('a+b') as lock:
        lock.seek(0, 2)
        if lock.tell() == 0:
            lock.write(b'0')
            lock.flush()
        lock.seek(0)
        try:
            msvcrt.locking(lock.fileno(), msvcrt.LK_NBLCK, 1)
        except OSError:
            raise SystemExit('C2 watcher is already running')
        STOP.unlink(missing_ok=True)
        save('starting')
        deadline = time.monotonic() + args.max_hours * 3600
        errors = empty_checks = 0
        last_counts = None
        last_progress = time.monotonic()
        while time.monotonic() < deadline:
            if STOP.exists():
                save('stopped_by_user')
                return
            try:
                client = management_client()
                config = client.request('/api/ai/kb/configuration', timeout=10)['data']['ingestion']
                if config['enabled'] is not True or config['localBatchEnabled'] is not False:
                    save('blocked_configuration', ingestionEnabled=config['enabled'],
                         localBatchEnabled=config['localBatchEnabled'])
                    return
                snapshot = summarize(client.request('/api/ai/kb/maintenance', timeout=30)['data'])
                if snapshot['ingestionEnabled'] is not True or snapshot['localBatchEnabled'] is not False:
                    save('blocked_configuration', **snapshot)
                    return
                errors = 0
                counts = tuple(snapshot[key] for key in ('pending', 'working', 'dead', 'active'))
                if counts != last_counts:
                    last_progress = time.monotonic()
                last_counts = counts
                empty_checks = empty_checks + 1 if counts[0] == 0 and counts[1] == 0 else 0
                if empty_checks >= 2:
                    save('observed_queue_drained', **snapshot, globalBackfillComplete=False)
                    return
                state = 'no_observed_progress' if time.monotonic() - last_progress >= 900 else 'observing_worker'
                save(state, **snapshot)
            except Exception as failure:
                errors += 1
                empty_checks = 0
                save('blocked_dependency' if errors >= 3 else 'dependency_unavailable',
                     consecutiveErrors=errors, errorCategory=type(failure).__name__)
                if errors >= 3:
                    return
            next_check = min(deadline, time.monotonic() + args.interval_seconds)
            while time.monotonic() < next_check:
                if STOP.exists():
                    save('stopped_by_user')
                    return
                time.sleep(min(1, max(0, next_check - time.monotonic())))
        save('deadline_reached')

def main():
    parser = argparse.ArgumentParser(description='Observe C2 consumption by the existing Java worker; never claims or resets jobs')
    parser.add_argument('action', choices=('watch', 'status', 'stop'), nargs='?', default='watch')
    parser.add_argument('--interval-seconds', type=int, default=60)
    parser.add_argument('--max-hours', type=float, default=8)
    args = parser.parse_args()
    if not 30 <= args.interval_seconds <= 3600 or not 0 < args.max_hours <= 24:
        parser.error('interval must be 30..3600 seconds; duration must be >0 and <=24 hours')
    PRIVATE.mkdir(parents=True, exist_ok=True)
    if args.action == 'status':
        print(LATEST.read_text(encoding='utf-8') if LATEST.exists() else '{"state":"not_started"}')
    elif args.action == 'stop':
        STOP.write_text('stop', encoding='ascii')
        print('C2 watcher stop requested; Java worker remains unchanged')
    else:
        watch(args)

if __name__ == '__main__':
    main()
