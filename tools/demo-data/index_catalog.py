import argparse
from concurrent.futures import ThreadPoolExecutor, as_completed
import json
import os
import sys
import threading

import requests

from seed import PRIVATE, save

LOCAL = threading.local()


def call(path):
    if not hasattr(LOCAL, 'session'):
        LOCAL.session = requests.Session()
        LOCAL.session.trust_env = False
        LOCAL.session.headers['token'] = os.environ['BOOKWORM_DEMO_TOKEN']
    result = LOCAL.session.post('http://127.0.0.1:8541'+path, timeout=90).json()
    if result.get('code') != 200:
        raise RuntimeError(f'Index operation returned business code {result.get("code")}')


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--apply', action='store_true')
    args = parser.parse_args()
    if not args.apply:
        print('Use --apply and a current project admin session to publish only this batch.')
        return
    manifest = json.loads((PRIVATE / 'manifest.json').read_text(encoding='utf-8'))
    targets = [album['id'] for album in manifest['albums'] if not album['draft']]
    completed, failures = [], []
    with ThreadPoolExecutor(max_workers=2) as workers:
        tasks = {workers.submit(call, f'/api/search/albumInfo/albumOnSale/{identity}'): identity for identity in targets}
        for future in as_completed(tasks):
            identity = tasks[future]
            try:
                future.result()
                completed.append(identity)
            except Exception as failure:
                failures.append({'albumId': identity, 'error': type(failure).__name__})
            save(PRIVATE / 'index-results.json', {'published': completed, 'failures': failures})
    if failures:
        raise SystemExit('Some batch albums were not indexed; inspect the private receipt.')
    call('/api/search/albumInfo/preRankingToCache')
    print(json.dumps({'indexedAlbums': len(completed), 'rankingRefreshed': True}))


if __name__ == '__main__':
    sys.stdout.reconfigure(encoding='utf-8')
    main()
