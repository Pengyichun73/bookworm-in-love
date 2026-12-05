import argparse
from concurrent.futures import ThreadPoolExecutor, as_completed
from decimal import Decimal
import hashlib
import json
import os
from pathlib import Path
import sys
import threading
import time

import requests

from beat_demo import analyze, lrc
from seed import PRIVATE, connection, save

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / 'tools/lyrics-manager'))
from lyrics_manager.lrc import parse

LOCAL = threading.local()
LOCK = threading.Lock()
ACTOR_ID = None


def duration_ms(value):
    return int(Decimal(str(value)) * 1000)


def session():
    if not hasattr(LOCAL, 'session'):
        LOCAL.session = requests.Session()
        LOCAL.session.trust_env = False
        LOCAL.session.headers['token'] = os.environ['BOOKWORM_DEMO_TOKEN']
    return LOCAL.session


def api(path, payload=None, files=None, form=None):
    response = session().request('POST' if payload is not None or files else 'GET', 'http://127.0.0.1:8500'+path,
                                 json=payload, files=files, data=form, timeout=60).json()
    if response.get('code') != 200:
        raise RuntimeError(f'Business response {response.get("code")} at {path}')
    return response.get('data')


def buy_album(album_id, tracks, state):
    directory = api(f'/api/album/trackInfo/findAlbumTrackPage/{album_id}/1/100')
    visibility = {int(row['trackId']): row.get('playable') for row in directory['records']}
    if any(track['id'] not in visibility for track in tracks):
        raise RuntimeError('Album directory did not include every target track')
    pending = [track for track in tracks if visibility[track['id']] is not True]
    if not pending:
        return
    conn = connection()
    try:
        with conn.cursor() as cursor:
            cursor.execute('SELECT pay_type,price_type FROM tingshu_album.album_info WHERE id=%s', (album_id,))
            album = cursor.fetchone()
    finally:
        conn.close()
    if album['pay_type'] == '0101':
        raise RuntimeError('A free track is not playable; permission was not bypassed')
    single = album['price_type'] == '0201'
    groups = [[track] for track in pending] if single else [pending]
    for selected in groups:
        scope = hashlib.sha256(','.join(str(track['id']) for track in sorted(selected, key=lambda track: track['id'])).encode()).hexdigest()[:12]
        purchase_file = PRIVATE / 'subtitles' / f'purchase-{album_id}-{scope}.json'
        if purchase_file.exists():
            purchase = json.loads(purchase_file.read_text(encoding='utf-8'))
        else:
            first = min(selected, key=lambda track: track['id'])
            quote = api('/api/order/orderInfo/trade', {'itemType': '1002' if single else '1001',
                        'itemId': first['id'] if single else album_id, 'trackCount': 0})
            quote['payWay'] = '1103'
            purchase = {'albumId': album_id, 'quote': quote}
            save(purchase_file, purchase)
        if not purchase.get('orderNo'):
            result = api('/api/order/orderInfo/submitOrder', purchase['quote'])
            purchase['orderNo'] = result['orderNo']
            save(purchase_file, purchase)
        for attempt in range(30):
            result = api('/api/order/orderInfo/balanceStatus/'+purchase['orderNo'])
            if result['fulfillmentStatus'] == 'completed':
                purchase['completed'] = True
                save(purchase_file, purchase)
                state.setdefault('purchaseOrderNos', []).append(purchase['orderNo'])
                break
            time.sleep(1)
        else:
            raise RuntimeError('Balance fulfillment is pending; no duplicate order was created')


def process(track, analyses, output):
    identity = track['id']
    report_path = output / f'{identity}.json'
    report = json.loads(report_path.read_text(encoding='utf-8')) if report_path.exists() else {'trackId': identity}
    file_id = str(track['media_file_id'])
    analysis = analyses[file_id]
    if report.get('published') and report.get('mediaFileId') == file_id and report.get('audioSha256') == analysis['audioSha256']:
        return report
    content = lrc(track['track_title'], analysis)
    parsed = parse(content, duration_ms(track['media_duration']))
    file_path = output / f'{identity}.lrc'
    file_path.write_text(content, encoding='utf-8')
    source = '原创嘟声节拍演示（非原歌词） · '+analysis['audioSha256'][:16]
    conn = connection()
    conn.autocommit(True)
    try:
        with conn.cursor() as cursor:
            cursor.execute('SELECT media_file_id,media_duration FROM tingshu_album.track_info WHERE id=%s', (identity,))
            detail = cursor.fetchone()
            if str(detail['media_file_id']) != file_id or abs(duration_ms(detail['media_duration'])-analysis['durationMs']) > 2:
                raise RuntimeError('Current media version or duration changed')
            published_sql = "SELECT r.* FROM tingshu_album.track_transcript_publication p JOIN tingshu_album.track_transcript_revision r ON r.id=p.revision_id WHERE p.track_id=%s AND r.status='approved'"
            cursor.execute(published_sql, (identity,))
            published = cursor.fetchone()
            if published and str(published['media_file_id']) == file_id:
                if any(cue['text'] != '嘟嘟嘟嘟' for cue in json.loads(published['cues_json'])):
                    report.update({'skipped': 'existing-published-content-preserved'})
                else:
                    report.update({'revisionId': published['id'], 'published': True, 'alreadyPublished': True,
                                   'mediaFileId': file_id, 'audioSha256': analysis['audioSha256']})
                save(report_path, report)
                return report
            if not report.get('revisionId'):
                cursor.execute('SELECT id FROM tingshu_album.track_transcript_revision WHERE track_id=%s AND media_file_id=%s AND submitter_id=%s AND content_hash=%s',
                               (identity, file_id, ACTOR_ID, parsed.content_hash))
                existing = cursor.fetchone()
                if existing:
                    report['revisionId'] = existing['id']
                else:
                    report['revisionId'] = api(f'/api/album/transcripts/tracks/{identity}',
                        files={'file': ('original-demo.lrc', content.encode('utf-8'), 'text/plain')},
                        form={'sourceName': source, 'rightsConfirmed': 'true'})
                save(report_path, report)
            cursor.execute('SELECT media_file_id,cues_json,status FROM tingshu_album.track_transcript_revision WHERE id=%s AND submitter_id=%s', (report['revisionId'], ACTOR_ID))
            preview = cursor.fetchone()
            if not preview or json.loads(preview['cues_json']) != parsed.cues or str(preview['media_file_id']) != file_id:
                raise RuntimeError('Uploaded cues differ from the original demo or media changed')
            if preview['status'] == 'pending':
                api(f'/api/album/transcripts/revisions/{report["revisionId"]}/review',
                    {'decision': 'approved', 'reason': '用户授权的原创嘟声演示。已机械核对媒体版本、时长和每句文本；节拍由本地音频估计，非原歌词，未声称人工逐字对齐。'})
            cursor.execute(published_sql, (identity,))
            confirmed = cursor.fetchone()
            if not confirmed or confirmed['id'] != report['revisionId']:
                raise RuntimeError('Published pointer did not match the submitted revision')
    finally:
        conn.close()
    report.update({'published': True, 'cueCount': len(parsed.cues), 'audioSha256': analysis['audioSha256'],
                   'estimatedBpm': analysis['estimatedBpm'], 'textKind': analysis['textKind'], 'mediaFileId': file_id})
    save(report_path, report)
    return report


def main():
    global ACTOR_ID
    parser = argparse.ArgumentParser()
    parser.add_argument('--apply', action='store_true')
    parser.add_argument('--workers', type=int, choices=range(1, 5), default=3)
    args = parser.parse_args()
    if not args.apply:
        print('Explicit --apply and BOOKWORM_DEMO_TOKEN are required for uploads, balance purchases and demo publication.')
        return
    profile = api('/api/user/auth/me')
    if 'SUPER_ADMIN' not in profile.get('roles', []):
        raise RuntimeError('A current project super-admin session is required; authentication was not bypassed')
    ACTOR_ID = int(profile['id'])
    manifest = json.loads((PRIVATE / 'manifest.json').read_text(encoding='utf-8'))
    output = PRIVATE / 'subtitles'
    output.mkdir(exist_ok=True)
    analyses = {}
    conn = connection()
    try:
        with conn.cursor() as cursor:
            for source in manifest['sources']:
                file_id = str(source['mediaFileId'])
                cursor.execute('SELECT media_duration FROM tingshu_album.track_info WHERE id=%s', (source['trackId'],))
                duration = duration_ms(cursor.fetchone()['media_duration'])
                cache = output / f'analysis-{source["sha256"]}.json'
                if cache.exists():
                    analysis = json.loads(cache.read_text(encoding='utf-8'))
                else:
                    analysis = analyze(source['path'], duration)
                    if analysis['audioSha256'] != source['sha256']:
                        raise RuntimeError('Media hash no longer matches import manifest')
                    save(cache, analysis)
                analyses[file_id] = analysis
            placeholders = ','.join(['%s']*len(analyses))
            cursor.execute('SELECT t.* FROM tingshu_album.track_info t JOIN tingshu_album.album_info a ON a.id=t.album_id '
                           f'WHERE t.media_file_id IN ({placeholders}) AND t.is_deleted=0 AND a.is_deleted=0 '
                           "AND t.status='0501' AND a.status='0301' AND t.is_open='1' AND a.is_open='1'", tuple(analyses))
            tracks = cursor.fetchall()
    finally:
        conn.close()
    groups = {}
    for track in tracks:
        groups.setdefault(track['album_id'], []).append(track)
    failures, completed = [], []
    for album_id, album_tracks in groups.items():
        try:
            buy_album(album_id, [{'id': row['id']} for row in album_tracks], {})
        except Exception as failure:
            failures.append({'albumId': album_id, 'error': type(failure).__name__, 'reason': str(failure)[:180]})
            continue
        with ThreadPoolExecutor(max_workers=args.workers) as pool:
            tasks = {pool.submit(process, track, analyses, output): track for track in album_tracks}
            for future in as_completed(tasks):
                track = tasks[future]
                try: completed.append(future.result())
                except Exception as failure: failures.append({'trackId': track['id'], 'error': type(failure).__name__, 'reason': str(failure)[:180]})
        save(output / 'summary.json', {'targetTracks': len(tracks), 'processed': len(completed), 'failures': failures,
                                       'published': sum(bool(row.get('published')) for row in completed), 'analysisCount': len(analyses)})
        print(json.dumps({'albumId': album_id, 'processed': len(completed), 'failures': len(failures)}), flush=True)
    save(output / 'summary.json', {'targetTracks': len(tracks), 'processed': len(completed), 'failures': failures,
                                   'published': sum(bool(row.get('published')) for row in completed), 'analysisCount': len(analyses)})
    if failures:
        raise SystemExit('Some operations failed; inspect the private summary before retrying.')


if __name__ == '__main__':
    sys.stdout.reconfigure(encoding='utf-8')
    main()
