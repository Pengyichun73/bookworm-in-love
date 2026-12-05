import argparse
from concurrent.futures import ThreadPoolExecutor, as_completed
import hashlib
import json
import os
from pathlib import Path
import secrets
import sys
import threading

import requests

from beat_demo import analyze
from seed import PRIVATE, ROOT, connection, insert, password_hash, save


DIRECTORY = PRIVATE / 'remaining-audio'
STATE_PATH = DIRECTORY / 'manifest.json'
SOURCE = ROOT / 'downloads/netease'
BATCH = 'remaining_music_261205'
LOCK = threading.Lock()
ALBUM_LOCKS = {}
LOCAL = threading.local()
GROUPS = {
    'slow': ('慢拍留声', '估算低于90 BPM', '#547565'),
    'steady': ('匀速漫游', '估算90至125 BPM', '#566c91'),
    'brisk': ('轻快声场', '估算125 BPM及以上', '#9a624e'),
}
TOKEN = None
ADMIN_ID = None


def persist(state):
    save(STATE_PATH, state)


def client():
    if not hasattr(LOCAL, 'client'):
        LOCAL.client = requests.Session()
        LOCAL.client.trust_env = False
        LOCAL.client.headers['token'] = TOKEN
    return LOCAL.client


def api(route, payload=None, files=None, method=None, port=8531):
    response = client().request(method or ('POST' if payload is not None or files else 'GET'),
                                f'http://127.0.0.1:{port}' + route, json=payload, files=files, timeout=(10, 600))
    if not response.ok:
        raise RuntimeError(f'HTTP {response.status_code} on {route}')
    result = response.json()
    if result.get('code') != 200:
        raise RuntimeError(f'Business code {result.get("code")} on {route}')
    return result.get('data')


def authenticate():
    global TOKEN, ADMIN_ID
    TOKEN = os.environ.get('BOOKWORM_DEMO_TOKEN')
    if not TOKEN:
        session_path = ROOT / 'frontend/.design/cloud-deployment/balance-acceptance/state.json'
        TOKEN = json.loads(session_path.read_text(encoding='utf-8-sig'))['admin']['token']
    profile = api('/api/user/auth/me', port=8511)
    if 'SUPER_ADMIN' not in profile.get('roles', []):
        raise RuntimeError('The existing project administrator session is required; login is not bypassed')
    ADMIN_ID = int(profile['id'])
    print(json.dumps({'authenticatedOperator': ADMIN_ID}), flush=True)


def prepare():
    DIRECTORY.mkdir(parents=True, exist_ok=True)
    (DIRECTORY / 'analysis').mkdir(exist_ok=True)
    (DIRECTORY / 'subtitles').mkdir(exist_ok=True)
    if STATE_PATH.exists():
        state = json.loads(STATE_PATH.read_text(encoding='utf-8'))
        if state.get('batch') != BATCH:
            raise RuntimeError('Import batch does not match')
    else:
        prior = json.loads((SOURCE / 'manifests/platform-import-30.json').read_text(encoding='utf-8'))
        downloaded = json.loads((SOURCE / 'manifests/download-liked-progress.json').read_text(encoding='utf-8'))
        excluded = {str(key) for key, row in prior['songs'].items() if row.get('trackId')}
        state = {'batch': BATCH, 'songs': {}, 'albums': {}, 'excludedImportedSongs': len(excluded)}
        for key, source in downloaded['songs'].items():
            if source.get('state') != 'downloaded' or str(key) in excluded:
                continue
            row = {field: source.get(field) for field in ['id', 'name', 'artists', 'album', 'duration_ms', 'path', 'sha256', 'url']}
            row['ownerSlot'] = len(state['songs']) % 2
            state['songs'][str(key)] = row
        persist(state)
    sys.path.insert(0, str(SOURCE / 'tools/python-packages'))
    from mutagen import File
    for index, row in enumerate(state['songs'].values(), 1):
        filename = Path(row['path']).resolve()
        if not filename.is_relative_to((SOURCE / 'audio').resolve()) or filename.suffix.lower() != '.mp3':
            raise RuntimeError('Unexpected media path')
        with filename.open('rb') as stream:
            digest = hashlib.file_digest(stream, 'sha256').hexdigest()
        if row['sha256'] != digest:
            raise RuntimeError('Downloaded media hash changed')
        cache = DIRECTORY / 'analysis' / f'{digest}.json'
        if cache.exists():
            analysis = json.loads(cache.read_text(encoding='utf-8'))
        else:
            media = File(filename)
            duration = round(media.info.length * 1000)
            analysis = analyze(filename, duration)
            save(cache, analysis)
        if analysis['audioSha256'] != digest:
            raise RuntimeError('Cached analysis does not match audio')
        bpm = analysis['estimatedBpm']
        row.update({'durationMs': analysis['durationMs'], 'estimatedBpm': bpm,
                    'group': 'slow' if bpm < 90 else 'steady' if bpm < 125 else 'brisk'})
        persist(state)
        print(json.dumps({'phase': 'analysis', 'completed': index, 'total': len(state['songs']), 'songId': row['id'], 'bpm': bpm}), flush=True)
    return state


def infrastructure(state):
    conn = connection()
    try:
        with conn.cursor() as cursor:
            cursor.execute("SELECT GET_LOCK('bookworm_remaining_music',0) AS acquired")
            if cursor.fetchone()['acquired'] != 1:
                raise RuntimeError('Another import setup is active')
            cursor.execute('SELECT id,status,is_deleted FROM tingshu_user.user_info WHERE id=12')
            owner = cursor.fetchone()
            if not owner or owner['status'] != '1' or owner['is_deleted']:
                raise RuntimeError('The existing creator is unavailable')
            username = 'demo_remaining_music'
            cursor.execute('SELECT id,intro,status FROM tingshu_user.user_info WHERE username=%s', (username,))
            owner = cursor.fetchone()
            if owner:
                if BATCH not in (owner['intro'] or '') or owner['status'] != '1':
                    raise RuntimeError('The new account name belongs to another purpose')
                new_id = owner['id']
            else:
                password = secrets.token_urlsafe(20) + '8a'
                save(DIRECTORY / 'account.json', {'account': username, 'password': password, 'purpose': BATCH})
                new_id = insert(cursor, 'tingshu_user.user_info', {'username': username, 'password': password_hash(password),
                    'wx_open_id': 'web:' + secrets.token_hex(16), 'nickname': '余音拾光·演示',
                    'avatar_url': '/avatars/listener-sky.svg', 'intro': f'演示音乐整理账号；非原作者，保留原艺人信息。批次 {BATCH}',
                    'status': '1', 'is_vip': 0, 'is_deleted': 0})
                insert(cursor, 'tingshu_account.user_account', {'user_id': new_id})
            state['owners'] = [12, new_id]
            cursor.execute('SELECT id FROM tingshu_album.base_attribute WHERE category1_id=1 AND attribute_name=%s AND is_deleted=0', ('估算节拍分组',))
            attributes = cursor.fetchall()
            if len(attributes) > 1:
                raise RuntimeError('Tempo attribute is ambiguous')
            attribute_id = attributes[0]['id'] if attributes else insert(cursor, 'tingshu_album.base_attribute', {'category1_id': 1, 'attribute_name': '估算节拍分组'})
            state['attributeId'] = attribute_id
            state['tagIds'] = {}
            for key, (_, name, _) in GROUPS.items():
                cursor.execute('SELECT id FROM tingshu_album.base_attribute_value WHERE attribute_id=%s AND value_name=%s AND is_deleted=0', (attribute_id, name))
                values = cursor.fetchall()
                if len(values) > 1:
                    raise RuntimeError('Tempo value is ambiguous')
                state['tagIds'][key] = values[0]['id'] if values else insert(cursor, 'tingshu_album.base_attribute_value', {'attribute_id': attribute_id, 'value_name': name})
            save(DIRECTORY / 'setup-pending.json', {'owners': state['owners'], 'attributeId': attribute_id, 'tagIds': state['tagIds']})
            conn.commit()
            persist(state)
    except Exception:
        conn.rollback()
        raise
    finally:
        conn.close()


def album_cover(group):
    from PIL import Image, ImageDraw
    filename = DIRECTORY / f'cover-{group}.png'
    if not filename.exists():
        image = Image.new('RGB', (512, 512), GROUPS[group][2])
        drawing = ImageDraw.Draw(image)
        drawing.ellipse((68, 68, 444, 444), outline='#ffffff', width=2)
        drawing.arc((138, 124, 374, 360), 180, 360, fill='#ffffff', width=17)
        drawing.rounded_rectangle((128, 236, 168, 324), radius=16, fill='#ffffff')
        drawing.rounded_rectangle((344, 236, 384, 324), radius=16, fill='#ffffff')
        for ordinal, height in enumerate([28, 66, 100, 58, 34]):
            left = 204 + ordinal * 22
            drawing.rounded_rectangle((left, 280-height/2, left+9, 280+height/2), radius=4, fill='#ffffff')
        image.save(filename)
    with filename.open('rb') as stream:
        return api('/api/album/fileUpload', files={'file': (filename.name, stream, 'image/png')})


def create_albums(state):
    combinations = sorted({(row['ownerSlot'], row['group']) for row in state['songs'].values()})
    for slot, group in combinations:
        key = f'{slot}:{group}'
        album = state['albums'].setdefault(key, {'ownerId': state['owners'][slot], 'group': group})
        if album.get('id'):
            continue
        title = f'演示·{GROUPS[group][0]} · {"听友选集" if slot == 0 else "余音拾光"}'
        marker = f'{BATCH}:{key}'
        conn = connection()
        try:
            with conn.cursor() as cursor:
                cursor.execute('SELECT id,user_id FROM tingshu_album.album_info WHERE album_title=%s AND album_intro LIKE %s AND is_deleted=0', (title, '%' + marker + '%'))
                existing = cursor.fetchall()
        finally:
            conn.close()
        if len(existing) > 1:
            raise RuntimeError('Ambiguous album recovery')
        if existing:
            album['id'] = existing[0]['id']
        else:
            album['cover'] = album.get('cover') or album_cover(group)
            persist(state)
            album['id'] = api('/api/album/albumInfo/saveAlbumInfo', {
                'albumTitle': title, 'category3Id': 1017, 'coverUrl': album['cover'], 'payType': '0101', 'priceType': '0202',
                'discount': -1, 'vipDiscount': -1, 'isOpen': '0', 'estimatedTrackCount': sum(row['ownerSlot'] == slot and row['group'] == group for row in state['songs'].values()),
                'albumIntro': f'【演示整理合集】{GROUPS[group][1]}，仅为本地信号分析估算，不表示真实曲风。保留原艺人信息，非官方专辑；封面为整理占位图，字幕为原创嘟声演示。{marker}',
                'albumRichIntro': '', 'albumAttributeValueVoList': [{'attributeId': state['attributeId'], 'valueId': state['tagIds'][group]}],
            })
        persist(state)
        print(json.dumps({'albumCreated': album['id'], 'owner': album['ownerId'], 'group': group}), flush=True)


def import_one(row, state):
    album = state['albums'][f'{row["ownerSlot"]}:{row["group"]}']
    marker = f'{BATCH}:netease:{row["id"]}'
    if row.get('trackId'):
        return
    conn = connection()
    try:
        with conn.cursor() as cursor:
            cursor.execute('SELECT id,media_file_id FROM tingshu_album.track_info WHERE album_id=%s AND track_intro LIKE %s AND is_deleted=0', (album['id'], '%' + marker + '%'))
            existing = cursor.fetchall()
    finally:
        conn.close()
    if len(existing) > 1:
        raise RuntimeError('Ambiguous track recovery')
    if existing:
        if row.get('mediaFileId') and row['mediaFileId'] != existing[0]['media_file_id']:
            raise RuntimeError('Recovered media differs')
        with LOCK:
            row.update({'trackId': existing[0]['id'], 'mediaFileId': existing[0]['media_file_id']})
            persist(state)
        return
    if not row.get('mediaFileId'):
        if row.get('uploadOutcomeUnknown'):
            raise RuntimeError('Previous VOD upload outcome is unknown; reconcile before another upload')
        if Path(row['path']).stat().st_size > 50 * 1024 * 1024:
            raise RuntimeError('Media exceeds the existing 50 MB upload limit')
        with LOCK:
            row['uploadOutcomeUnknown'] = True
            persist(state)
        with Path(row['path']).open('rb') as stream:
            uploaded = api('/api/album/trackInfo/uploadTrack', files={'file': (Path(row['path']).name, stream, 'audio/mpeg')})
        if not uploaded.get('mediaFileId'):
            raise RuntimeError('Upload did not return a media ID')
        with LOCK:
            row.update({'mediaFileId': uploaded['mediaFileId'], 'uploadOutcomeUnknown': False})
            persist(state)
    title = (row['name'] + ' — ' + ' / '.join(row['artists']))[:200]
    payload = {
        'albumId': album['id'], 'mediaFileId': row['mediaFileId'], 'trackTitle': title,
        'trackIntro': f'{marker}\n原艺人：{" / ".join(row["artists"])}\n原专辑：{row["album"]}\n本地估算 {row["estimatedBpm"]} BPM，非人工曲风标注；字幕仅为原创嘟声演示。'[:255],
        'trackRichIntro': '', 'coverUrl': album.get('cover', ''), 'isOpen': '0',
    }
    with ALBUM_LOCKS[album['id']]:
        track_id = api('/api/album/trackInfo/saveTrackInfo', payload)
    with LOCK:
        row.update({'trackId': track_id, 'albumId': album['id'], 'ownerId': album['ownerId']})
        persist(state)


def publish(state):
    conn = connection()
    try:
        with conn.cursor() as cursor:
            snapshot = {'albums': [], 'tracks': []}
            for album in state['albums'].values():
                cursor.execute('SELECT id,user_id,is_open,status,pay_type FROM tingshu_album.album_info WHERE id=%s FOR UPDATE', (album['id'],))
                previous = cursor.fetchone()
                if previous['user_id'] not in [ADMIN_ID, album['ownerId']] or previous['pay_type'] != '0101':
                    raise RuntimeError('Album ownership or pricing changed')
                snapshot['albums'].append(previous)
                cursor.execute('SELECT id,user_id,media_file_id FROM tingshu_album.track_info WHERE album_id=%s AND is_deleted=0 FOR UPDATE', (album['id'],))
                tracks = cursor.fetchall()
                expected = [row for row in state['songs'].values() if state['albums'][f'{row["ownerSlot"]}:{row["group"]}']['id'] == album['id']]
                if {track['id'] for track in tracks} != {row['trackId'] for row in expected}:
                    raise RuntimeError('Unexpected track entered this album')
                for track in tracks:
                    if int(track['user_id']) not in [ADMIN_ID, album['ownerId']]:
                        raise RuntimeError('Track ownership changed')
                snapshot['tracks'].extend(tracks)
                cursor.execute("UPDATE tingshu_album.album_info SET user_id=%s,is_open='1',update_time=NOW() WHERE id=%s", (album['ownerId'], album['id']))
                cursor.execute("UPDATE tingshu_album.track_info SET user_id=%s,is_open='1',update_time=NOW() WHERE album_id=%s", (str(album['ownerId']), album['id']))
            before = DIRECTORY / 'before-publication.json'
            if not before.exists():
                save(before, snapshot)
            conn.commit()
            state['published'] = True
            persist(state)
    except Exception:
        conn.rollback()
        raise
    finally:
        conn.close()


def subtitles(state):
    import subtitles as shared
    os.environ['BOOKWORM_DEMO_TOKEN'] = TOKEN
    shared.ACTOR_ID = ADMIN_ID
    conn = connection()
    try:
        with conn.cursor() as cursor:
            ids = [row['trackId'] for row in state['songs'].values()]
            cursor.execute(f'SELECT * FROM tingshu_album.track_info WHERE id IN ({",".join(["%s"] * len(ids))})', ids)
            tracks = {row['id']: row for row in cursor.fetchall()}
    finally:
        conn.close()
    for index, row in enumerate(state['songs'].values(), 1):
        track = tracks[row['trackId']]
        analysis = json.loads((DIRECTORY / 'analysis' / f'{row["sha256"]}.json').read_text(encoding='utf-8'))
        duration = shared.duration_ms(track['media_duration'])
        if abs(analysis['durationMs'] - duration) > 2000:
            raise RuntimeError('Cloud duration differs from local media')
        analysis['durationMs'] = duration
        analysis['cueTimesMs'] = [value for value in analysis['cueTimesMs'] if value < duration - 100]
        result = shared.process(track, {str(track['media_file_id']): analysis}, DIRECTORY / 'subtitles')
        if not result.get('published'):
            raise RuntimeError('Subtitle publication was not confirmed')
        row['subtitlesPublished'] = True
        persist(state)
        print(json.dumps({'phase': 'subtitles', 'completed': index, 'total': len(tracks), 'trackId': track['id']}), flush=True)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--apply', action='store_true')
    parser.add_argument('--prepare', action='store_true')
    parser.add_argument('--workers', type=int, choices=[1, 2], default=2)
    args = parser.parse_args()
    if not args.apply and not args.prepare:
        print('Use --prepare for local analysis; --apply uploads remaining audio, assigns owners, publishes demo subtitles and indexes the new albums.')
        return
    state = prepare()
    if not args.apply:
        return
    authenticate()
    infrastructure(state)
    create_albums(state)
    for album in state['albums'].values():
        ALBUM_LOCKS[album['id']] = threading.Lock()
    failures = []
    with ThreadPoolExecutor(max_workers=args.workers) as pool:
        tasks = {pool.submit(import_one, row, state): row for row in state['songs'].values()}
        completed = 0
        for future in as_completed(tasks):
            row = tasks[future]
            try:
                future.result()
                completed += 1
            except Exception as failure:
                failures.append({'songId': row['id'], 'error': type(failure).__name__, 'reason': str(failure)[:180]})
                for task in tasks:
                    task.cancel()
                break
            print(json.dumps({'phase': 'upload', 'completed': completed, 'total': len(tasks), 'songId': row['id'], 'trackId': row.get('trackId')}), flush=True)
    if failures:
        save(DIRECTORY / 'failures.json', failures)
        raise SystemExit('Import stopped; inspect the private failure report before resuming.')
    publish(state)
    subtitles(state)
    for album in state['albums'].values():
        api(f'/api/search/albumInfo/albumOnSale/{album["id"]}', payload={}, port=8541)
        album['indexed'] = True
        persist(state)
    api('/api/search/albumInfo/preRankingToCache', payload={}, port=8541)
    result = {'owners': state['owners'], 'albums': len(state['albums']), 'tracks': len(state['songs']),
              'subtitlesPublished': sum(bool(row.get('subtitlesPublished')) for row in state['songs'].values()),
              'indexedAlbums': sum(bool(album.get('indexed')) for album in state['albums'].values())}
    save(DIRECTORY / 'summary.json', result)
    print(json.dumps(result), flush=True)


if __name__ == '__main__':
    sys.stdout.reconfigure(encoding='utf-8')
    main()
