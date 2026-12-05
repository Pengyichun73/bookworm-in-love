import argparse
import json
from pathlib import Path
import subprocess
import sys

from seed import PRIVATE, ROOT, mongo_payload, save, sync_stats, validate_manifest

def remote(command, timeout=30):
    result = subprocess.run(['workbench', 'exec', '--instance-id', 'i-f8zdkt01e78n6tgww1al',
        '--region', 'cn-heyuan', '--command', command, '--timeout', str(timeout), '--output', 'json'],
        capture_output=True, encoding='utf-8', errors='replace', timeout=timeout+20)
    if result.returncode:
        raise RuntimeError('Workbench command failed; inspect the managed connection')
    return json.loads(result.stdout)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--apply', action='store_true')
    args = parser.parse_args()
    if not args.apply:
        print('Use --apply to import only the deterministic demo documents.')
        return
    manifest = json.loads((PRIVATE / 'manifest.json').read_text(encoding='utf-8'))
    validate_manifest(manifest)
    payload = mongo_payload(manifest)
    if not (PRIVATE / 'mongo-previous.json').exists():
        save(PRIVATE / 'mongo-previous.json', {})
    owners = {person['id'] for person in manifest['users']}
    previous = json.loads((PRIVATE / 'mongo-previous.json').read_text(encoding='utf-8'))
    for groups in [payload, previous]:
        if any(row.get('userId') not in owners for rows in groups.values() for row in rows):
            raise RuntimeError('A document belongs to an account outside the demo manifest')
    for filename, source in [('payload.json', PRIVATE / 'mongo-payload.json'),
                             ('previous.json', PRIVATE / 'mongo-previous.json'),
                             ('seed.js', Path(__file__).with_name('mongo_seed.js'))]:
        destination = '/opt/bookworm-middleware/demo-261205/' + filename
        if filename == 'payload.json':
            result = remote('mkdir -p /opt/bookworm-middleware/demo-261205')
            if result.get('exitCode', 0) != 0:
                raise RuntimeError('Could not prepare import directory')
        response = subprocess.run(['workbench', 'upload', str(source.resolve()), destination,
            '--instance-id', 'i-f8zdkt01e78n6tgww1al', '--region', 'cn-heyuan', '--force', '--output', 'json'],
            capture_output=True, encoding='utf-8', errors='replace', timeout=180)
        if response.returncode:
            raise RuntimeError('Workbench upload failed; no credentials were printed')
    command = "docker cp /opt/bookworm-middleware/demo-261205/payload.json bookworm-middleware-mongodb-1:/tmp/bookworm-demo-payload.json && docker cp /opt/bookworm-middleware/demo-261205/previous.json bookworm-middleware-mongodb-1:/tmp/bookworm-demo-previous.json && docker cp /opt/bookworm-middleware/demo-261205/seed.js bookworm-middleware-mongodb-1:/tmp/bookworm-demo-seed.js && docker exec bookworm-middleware-mongodb-1 sh -c 'mongo --quiet --username \"$MONGO_INITDB_ROOT_USERNAME\" --password \"$MONGO_INITDB_ROOT_PASSWORD\" --authenticationDatabase admin /tmp/bookworm-demo-seed.js'"
    result = remote(command, 300)
    save(PRIVATE / 'mongo-import-response.json', result)
    lines = result.get('stdout', result.get('output', '')).splitlines()
    receipt = next((json.loads(line) for line in reversed(lines) if line.startswith('{') and 'records' in line), None)
    if not receipt or receipt['records'] != sum(map(len, payload.values())):
        raise RuntimeError('Mongo import has no matching receipt; statistics were not published')
    save(PRIVATE / 'mongo-import-result.json', receipt)
    sync_stats(manifest, payload)
    print(json.dumps(receipt))


if __name__ == '__main__':
    sys.stdout.reconfigure(encoding='utf-8')
    main()
