import argparse
import json
import subprocess
from pathlib import Path


ROOT = Path(__file__).resolve().parents[2]
PRIVATE = ROOT / 'frontend/.design/cloud-deployment'
SSH_CONTAINER = 'bookworm-local-ssh-tunnel-1'


def request(path, method='GET', body=None, management=True, timeout=115):
    config = ''
    if management:
        result = subprocess.run(['docker', 'inspect', 'bookworm-local-service-ai-1'],
                                capture_output=True, text=True, encoding='utf-8', check=True)
        environment = dict(item.split('=', 1) for item in json.loads(result.stdout)[0]['Config']['Env'] if '=' in item)
        key = environment.get('AI_OPS_KEY', '')
        if not key:
            raise RuntimeError('Existing AI management credential unavailable')
        config = 'header = "X-AI-Ops-Key: ' + key.replace('\\', '\\\\').replace('"', '\\"') + '"\n'
    if body is not None:
        config += 'data-binary = "' + json.dumps(body, ensure_ascii=False).replace('\\', '\\\\').replace('"', '\\"') + '"\n'
    result = subprocess.run(['docker', 'exec', '-i', SSH_CONTAINER, 'curl', '-sS', '--max-time', str(timeout),
                             '--config', '-', '-X', method, '-H', 'Content-Type: application/json',
                             '-w', '\nHTTP_STATUS:%{http_code}', 'http://127.0.0.1:8591' + path],
                            input=config, capture_output=True, text=True, encoding='utf-8', timeout=timeout + 5)
    if result.returncode:
        raise RuntimeError('Existing AI request transport failed; no automatic replay')
    content, status = result.stdout.rsplit('\nHTTP_STATUS:', 1)
    if status != '200':
        raise RuntimeError('Existing AI request returned HTTP ' + status)
    try:
        payload = json.loads(content)
    except json.JSONDecodeError as failure:
        diagnostic = PRIVATE / 'ai-complete-acceptance/u0-u2/response-format-error.txt'
        diagnostic.parent.mkdir(parents=True, exist_ok=True)
        diagnostic.write_text(content, encoding='utf-8')
        raise RuntimeError('AI response is not valid JSON; private evidence: ' + str(diagnostic)) from failure
    if payload.get('code') != 200:
        raise RuntimeError('Existing AI request business status: ' + str(payload.get('code')))
    return payload


def main():
    parser = argparse.ArgumentParser(description='Bounded maintenance on existing AI service; never enables global ingestion')
    parser.add_argument('operation', choices=['configuration', 'status', 'scan', 'refresh', 'build', 'cleanup'])
    parser.add_argument('--kind', choices=['faq', 'album', 'track', 'transcript'])
    parser.add_argument('--id', type=int)
    parser.add_argument('--limit', type=int, default=5)
    args = parser.parse_args()
    if args.operation in ('configuration', 'status'):
        payload = request('/api/ai/kb/' + ('maintenance' if args.operation == 'status' else 'configuration'))
    elif args.operation == 'scan':
        if not args.kind or not 1 <= args.limit <= 10:
            parser.error('scan requires --kind and --limit 1..10')
        payload = request('/api/ai/kb/maintenance/scan', 'POST', {'kind': args.kind, 'limit': args.limit})
    else:
        if not args.id or args.id < 1 or (args.operation != 'cleanup' and not args.kind):
            parser.error('a positive --id and appropriate --kind are required')
        if args.operation == 'refresh' and args.kind == 'track':
            parser.error('track refresh uses the bounded track scan; no unsupported endpoint is called')
        path = ('/api/ai/kb/revisions/' + str(args.id) + '/cleanup') if args.operation == 'cleanup' else (
            '/api/ai/kb/sources/' + args.kind + '/' + str(args.id) + '/' + args.operation)
        payload = request(path, 'POST')
    output = PRIVATE / 'ai-complete-acceptance/u0-u2'
    output.mkdir(parents=True, exist_ok=True)
    name = args.operation + ('-' + args.kind if args.kind else '') + ('-' + str(args.id) if args.id else '')
    (output / (name + '.json')).write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding='utf-8')
    print(json.dumps({'operation': args.operation, 'code': payload['code'], 'evidence': str(output / (name + '.json'))}, ensure_ascii=False))


if __name__ == '__main__':
    main()
