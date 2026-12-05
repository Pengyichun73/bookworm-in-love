import argparse
import json
import os
import sys

import requests

from seed import PRIVATE, save


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--apply', action='store_true')
    args = parser.parse_args()
    if not args.apply:
        print('Use --apply to add three new demo items to the current operator profile through existing APIs.')
        return
    session = requests.Session()
    session.trust_env = False
    session.headers['token'] = os.environ['BOOKWORM_DEMO_TOKEN']

    def call(path, payload=None):
        result = session.request('POST' if payload is not None else 'GET', 'http://127.0.0.1:8500'+path, json=payload, timeout=30).json()
        if result.get('code') != 200:
            raise RuntimeError(f'Business response {result.get("code")} at {path}')
        return result.get('data')

    owner = call('/api/user/auth/me')
    if 'SUPER_ADMIN' not in owner.get('roles', []):
        raise RuntimeError('Expected the current project operator session')
    manifest = json.loads((PRIVATE / 'manifest.json').read_text(encoding='utf-8'))
    receipt = PRIVATE / f'operator-{owner["id"]}.json'
    if receipt.exists():
        print(json.dumps({'alreadySeeded': True, 'userId': owner['id']}))
        return
    records = []
    for album in [item for item in manifest['albums'] if not item['draft'] and item['payType'] == '0101'][:3]:
        track = next(item for item in manifest['tracks'] if item['albumId'] == album['id'])
        if not call(f'/api/user/userInfo/isCollect/{track["id"]}'):
            call(f'/api/user/userInfo/collect/{track["id"]}')
        call(f'/api/user/userInfo/subscribe/{album["id"]}/true')
        previous = call(f'/api/user/userListenProcess/getTrackBreakSecond/{track["id"]}')
        if not previous:
            call('/api/user/userListenProcess/updateListenProcess', {'albumId': album['id'], 'trackId': track['id'],
                                                                    'breakSecond': round(min(45, track['duration']/3), 2)})
        records.append({'albumId': album['id'], 'trackId': track['id'], 'kind': 'explicit-synthetic-operator-activity'})
    overview = call('/api/user/profile/overview')
    save(receipt, {'userId': owner['id'], 'records': records, 'counts': overview['counts']})
    print(json.dumps({'operatorItemsAdded': len(records), 'overviewCounts': overview['counts']}))


if __name__ == '__main__':
    sys.stdout.reconfigure(encoding='utf-8')
    main()
