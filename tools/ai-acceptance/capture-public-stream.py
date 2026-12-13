import argparse
import datetime
import importlib.util
import json
from pathlib import Path
import secrets
import time
from urllib.request import getproxies

import requests


ROOT = Path(__file__).resolve().parents[2]
PRIVATE = ROOT / 'frontend/.design/ai-evaluation/outputs'
SPEC = importlib.util.spec_from_file_location('observation', Path(__file__).with_name('observe-capabilities.py'))
observation = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(observation)


def parse_events(raw):
    text = raw.decode('utf-8-sig', errors='strict').replace('\r\n', '\n').replace('\r', '\n')
    events = []
    for frame in text.split('\n\n'):
        event = 'message'
        data = []
        for line in frame.split('\n'):
            if not line or line.startswith(':'):
                continue
            field, separator, value = line.partition(':')
            if value.startswith(' '):
                value = value[1:]
            if field == 'event':
                event = value
            elif field == 'data':
                data.append(value if separator else '')
        if data:
            events.append({'event': event, 'data': json.loads('\n'.join(data))})
    if not text.endswith('\n\n'):
        raise ValueError('SSE ended with an incomplete frame')
    return events


def capture(directory):
    destination = directory / 'public-stream-utf8.json'
    raw_path = directory / 'public-stream-utf8.sse'
    if destination.exists() or raw_path.exists():
        raise RuntimeError('Capture already exists; never repeat a request or overwrite evidence')
    cases = json.loads((directory / 'cases.json').read_text(encoding='utf-8'))
    case = next(item for item in cases if item['caseId'] == 'C01')
    if case['request'] != {'question': '最近新增的公开专辑有哪些？'}:
        raise RuntimeError('Only the observed deterministic catalog question is allowed')
    binding = ROOT / 'frontend/.design/cloud-deployment/public-access/service-token.json'
    token = json.loads(binding.read_text(encoding='utf-8'))
    headers = {'CF-Access-Client-Id': token['client_id'],
               'CF-Access-Client-Secret': token['client_secret'],
               'Accept': 'text/event-stream'}
    report = {'capturedAt': datetime.datetime.now(datetime.timezone.utc).isoformat(),
              'scope': 'one public deterministic catalog request; no retries or business writes',
              'request': dict(case['request'], sessionId='observe-public-utf8-' + secrets.token_hex(12)),
              'providerCalls': None, 'reportedTokens': None, 'usageComplete': False}
    session = requests.Session()
    session.trust_env = False
    session.proxies.update({key: value for key, value in getproxies().items() if key in ['http', 'https']})
    started = time.monotonic()
    try:
        with observation.Database() as database:
            with session.post('https://listen-api.takagihub.online/api/ai/chat/stream',
                              headers=headers, json=report['request'], timeout=(10, 45),
                              allow_redirects=False, stream=True) as response:
                report.update(http=response.status_code, contentType=response.headers.get('Content-Type'))
                if response.status_code != 200 or 'text/event-stream' not in report['contentType']:
                    raise RuntimeError('Public stream unavailable; no retry')
                chunks = []
                total = 0
                for chunk in response.iter_content(chunk_size=8192):
                    total += len(chunk)
                    if total > 2 * 1024 * 1024 or time.monotonic() - started > 55:
                        raise RuntimeError('Public capture exceeded byte/time limit')
                    chunks.append(chunk)
                raw = b''.join(chunks)
                raw_path.write_bytes(raw)
            events = parse_events(raw)
            report['events'] = events
            results = [item['data'] for item in events if item['event'] == 'result']
            metadata = [item['data'] for item in events if item['event'] == 'meta']
            endings = [item['data'] for item in events if item['event'] == 'done']
            if len(results) != 1 or len(metadata) != 1 or len(endings) != 1:
                raise RuntimeError('Missing or duplicate SSE terminal/metadata events')
            result = results[0]
            trace = metadata[0]['traceId']
            if result.get('traceId') != trace or endings[0].get('traceId') != trace:
                raise RuntimeError('Stream trace mismatch')
            delta = ''.join(item['data'].get('text', '') for item in events if item['event'] == 'delta')
            if delta != result.get('answer') or not delta or '\ufffd' in delta:
                raise RuntimeError('UTF-8 answer/delta mismatch')
            report.update(result=result, deltaMatches=True)
            for attempt in range(20):
                rows = database.query('SELECT provider_calls,reported_tokens,usage_complete FROM ai_kb_request_metric WHERE trace_id=%s ORDER BY id DESC LIMIT 1', (trace,))
                if rows:
                    usage = rows[0]
                    report.update(providerCalls=usage['provider_calls'], reportedTokens=usage['reported_tokens'],
                                  usageComplete=bool(usage['usage_complete']))
                    break
                time.sleep(.25)
            if report['providerCalls'] != 0 or not report['usageComplete']:
                raise RuntimeError('Expected zero provider calls with complete per-trace usage')
            if result.get('queryStatus') != 'ok' or result.get('retrievalMode') != 'business':
                raise RuntimeError('Unexpected deterministic catalog outcome')
    except Exception as failure:
        report['failureType'] = type(failure).__name__
        raise
    finally:
        session.close()
        report['elapsedMs'] = round((time.monotonic() - started) * 1000)
        destination.write_text(json.dumps(report, ensure_ascii=False, default=str, indent=2), encoding='utf-8')
        print(json.dumps({key: report.get(key) for key in ['http', 'deltaMatches', 'providerCalls', 'reportedTokens', 'usageComplete', 'failureType']}, ensure_ascii=False))


def main():
    parser = argparse.ArgumentParser(description='Explicit single public SSE capture; strict UTF-8, no retries')
    parser.add_argument('--batch', required=True)
    arguments = parser.parse_args()
    if not arguments.batch.replace('-', '').replace('_', '').isalnum():
        parser.error('Invalid existing batch name')
    directory = (PRIVATE / arguments.batch).resolve()
    if not directory.is_relative_to(PRIVATE.resolve()) or not (directory / 'cases.json').is_file():
        parser.error('An existing private observation batch is required')
    capture(directory)


if __name__ == '__main__':
    main()
