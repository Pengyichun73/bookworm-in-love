import argparse
from concurrent.futures import ThreadPoolExecutor, as_completed
from decimal import Decimal
import hashlib
import json
import os
from pathlib import Path
import secrets
import sys
import threading

from beat_demo import analyze
import import_remaining_audio as media
from seed import PRIVATE, ROOT, connection, insert, password_hash, save
import subtitles as shared


POLICIES = [
    {'code': 'free', 'label': '免费馆', 'payType': '0101', 'priceType': '0202', 'price': 0},
    {'code': 'vip', 'label': 'VIP馆', 'payType': '0102', 'priceType': '0202', 'price': 6.4},
    {'code': 'single', 'label': '单曲馆', 'payType': '0103', 'priceType': '0201', 'price': 1.2},
    {'code': 'album', 'label': '整辑馆', 'payType': '0103', 'priceType': '0202', 'price': 6.4},
]


def prepare(playlist_id, directory):
    downloaded = json.loads((directory / 'downloads.json').read_text(encoding='utf-8'))
    if len(downloaded['records']) != len(downloaded['songs']):
        raise RuntimeError('Playlist download is incomplete; do not freeze a partial import')
    if media.STATE_PATH.exists():
        state = json.loads(media.STATE_PATH.read_text(encoding='utf-8'))
    else:
        state = {'playlistId': playlist_id, 'batch': media.BATCH, 'songs': {}, 'albums': {}, 'unavailable': []}
        for source in downloaded['songs']:
            row = downloaded['records'][str(source['id'])]
            if row['status'] not in ['downloaded', 'reused']:
                state['unavailable'].append({'songId': source['id'], 'name': source['name'], 'reason': row.get('reason')})
                continue
            state['songs'][str(source['id'])] = {**row, 'ownerSlot': len(state['songs']) % len(POLICIES)}
        media.persist(state)
    if not state['songs']:
        raise RuntimeError('No complete playable files were downloaded')
    sys.path.insert(0, str(ROOT / 'downloads/netease/tools/python-packages'))
    from mutagen import File
    for index, row in enumerate(state['songs'].values(), 1):
        filename = Path(row['path']).resolve()
        if not filename.is_relative_to((ROOT / 'downloads').resolve()):
            raise RuntimeError('Unexpected media path')
        if filename.stat().st_size > 50 * 1024 * 1024:
            raise RuntimeError('A media file exceeds the existing upload limit')
        with filename.open('rb') as stream:
            digest = hashlib.file_digest(stream, 'sha256').hexdigest()
        if digest != row['sha256']:
            raise RuntimeError('Local audio differs from the download receipt')
        cache = media.DIRECTORY / 'analysis' / f'{digest}.json'
        if cache.exists():
            analysis = json.loads(cache.read_text(encoding='utf-8'))
        else:
            duration = round(File(filename).info.length * 1000)
            analysis = analyze(filename, duration)
            save(cache, analysis)
        if analysis['audioSha256'] != digest:
            raise RuntimeError('Analysis belongs to another audio file')
        bpm = analysis['estimatedBpm']
        row.update({'durationMs': analysis['durationMs'], 'estimatedBpm': bpm,
                    'group': 'slow' if bpm < 90 else 'steady' if bpm < 125 else 'brisk'})
        media.persist(state)
        print(json.dumps({'phase': 'analysis', 'completed': index, 'total': len(state['songs'])}), flush=True)
    return state


def infrastructure(state):
    conn = connection()
    try:
        with conn.cursor() as cursor:
            cursor.execute("SELECT GET_LOCK('bookworm_playlist_setup',0) acquired")
            if cursor.fetchone()['acquired'] != 1:
                raise RuntimeError('Another playlist setup is active')
            credentials = {}
            owners = []
            for index, policy in enumerate(POLICIES):
                username = f'demo_p{state["playlistId"]}_{policy["code"]}'
                cursor.execute('SELECT id,intro,status,is_deleted FROM tingshu_user.user_info WHERE username=%s', (username,))
                existing = cursor.fetchone()
                if existing:
                    if state['batch'] not in (existing['intro'] or '') or existing['status'] != '1' or existing['is_deleted']:
                        raise RuntimeError('Existing account does not match this batch')
                    identity = existing['id']
                else:
                    password = secrets.token_urlsafe(20) + '8a'
                    credentials[username] = {'password': password, 'purpose': state['batch']}
                    pending = media.DIRECTORY / 'accounts-pending.json'
                    prior = json.loads(pending.read_text(encoding='utf-8')) if pending.exists() else {}
                    save(pending, {**prior, **credentials})
                    identity = insert(cursor, 'tingshu_user.user_info', {'username': username, 'password': password_hash(password),
                        'wx_open_id': 'web:' + secrets.token_hex(16), 'nickname': '华语新声·' + policy['label'],
                        'intro': f'演示音乐整理账号，非歌手本人；{state["batch"]}。作品保留原艺人信息。',
                        'avatar_url': '/avatars/listener-' + ['mint', 'lilac', 'coral', 'teal'][index] + '.svg',
                        'is_vip': 0, 'status': '1', 'is_deleted': 0})
                    insert(cursor, 'tingshu_account.user_account', {'user_id': identity})
                owners.append(identity)
            cursor.execute('SELECT id FROM tingshu_album.base_attribute WHERE category1_id=1 AND attribute_name=%s AND is_deleted=0', ('估算节拍分组',))
            attributes = cursor.fetchall()
            if len(attributes) != 1:
                raise RuntimeError('The existing music tempo attribute must be unique')
            state['attributeId'] = attributes[0]['id']
            state['tagIds'] = {}
            for group, (_, label, _) in media.GROUPS.items():
                cursor.execute('SELECT id FROM tingshu_album.base_attribute_value WHERE attribute_id=%s AND value_name=%s AND is_deleted=0', (state['attributeId'], label))
                values = cursor.fetchall()
                if len(values) != 1:
                    raise RuntimeError('The existing tempo value must be unique')
                state['tagIds'][group] = values[0]['id']
            state['owners'] = owners
            if 'accountBefore' not in state:
                cursor.execute('SELECT available_amount,total_pay_amount FROM tingshu_account.user_account WHERE user_id=%s', (media.ADMIN_ID,))
                state['accountBefore'] = cursor.fetchone()
                cursor.execute('SELECT COUNT(*) total FROM tingshu_order.order_info WHERE user_id=%s', (media.ADMIN_ID,))
                state['accountBefore']['orderCount'] = cursor.fetchone()['total']
            save(media.DIRECTORY / 'setup-pending.json', state)
            conn.commit()
            media.persist(state)
            pending = media.DIRECTORY / 'accounts-pending.json'
            if pending.exists():
                save(media.DIRECTORY / 'accounts.json', json.loads(pending.read_text(encoding='utf-8')))
    except Exception:
        conn.rollback()
        raise
    finally:
        conn.close()


def create_albums(state):
    for slot, group in sorted({(row['ownerSlot'], row['group']) for row in state['songs'].values()}):
        key = f'{slot}:{group}'
        policy = POLICIES[slot]
        album = state['albums'].setdefault(key, {'ownerId': state['owners'][slot], 'group': group, 'policy': policy})
        if album.get('id'):
            continue
        title = f'华语新声·{media.GROUPS[group][0]} · {policy["label"]}'
        marker = f'{state["batch"]}:{key}'
        conn = connection()
        try:
            with conn.cursor() as cursor:
                cursor.execute('SELECT id FROM tingshu_album.album_info WHERE album_title=%s AND album_intro LIKE %s AND is_deleted=0', (title, '%' + marker + '%'))
                existing = cursor.fetchall()
        finally:
            conn.close()
        if len(existing) > 1:
            raise RuntimeError('Ambiguous album recovery')
        expected = sum(row['ownerSlot'] == slot and row['group'] == group for row in state['songs'].values())
        album['previewCount'] = 1 if policy['payType'] != '0101' and expected > 1 else 0
        if existing:
            album['id'] = existing[0]['id']
        else:
            album['cover'] = album.get('cover') or media.album_cover(group)
            media.persist(state)
            album['id'] = media.api('/api/album/albumInfo/saveAlbumInfo', {'albumTitle': title, 'category3Id': 1017,
                'coverUrl': album['cover'], 'payType': policy['payType'], 'priceType': policy['priceType'], 'price': policy['price'],
                'tracksForFree': album['previewCount'], 'discount': -1, 'vipDiscount': -1, 'isOpen': '0',
                'estimatedTrackCount': expected, 'albumRichIntro': '',
                'albumIntro': f'【演示整理歌单】来源网易云歌单 {state["playlistId"]}，保留原艺人，非官方专辑；{media.GROUPS[group][1]}为算法估算。字幕为原创嘟声，非原歌词。{marker}',
                'albumAttributeValueVoList': [{'attributeId': state['attributeId'], 'valueId': state['tagIds'][group]}]})
        media.persist(state)
        print(json.dumps({'album': album['id'], 'owner': album['ownerId'], 'policy': policy['code'], 'tracks': expected}), flush=True)


def publish(state):
    conn = connection()
    try:
        with conn.cursor() as cursor:
            snapshot = []
            for album in state['albums'].values():
                cursor.execute('SELECT * FROM tingshu_album.album_info WHERE id=%s FOR UPDATE', (album['id'],))
                current = cursor.fetchone()
                policy = album['policy']
                if current['user_id'] not in [media.ADMIN_ID, album['ownerId']] or current['pay_type'] != policy['payType'] or current['price_type'] != policy['priceType']:
                    raise RuntimeError('Album ownership or pricing changed')
                if policy['payType'] != '0101' and current['price'] != Decimal(str(policy['price'])):
                    raise RuntimeError('Album price changed')
                cursor.execute('SELECT id,user_id,media_file_id FROM tingshu_album.track_info WHERE album_id=%s AND is_deleted=0 FOR UPDATE', (album['id'],))
                tracks = cursor.fetchall()
                expected = [row for row in state['songs'].values() if state['albums'][f'{row["ownerSlot"]}:{row["group"]}']['id'] == album['id']]
                if {row['id'] for row in tracks} != {row['trackId'] for row in expected}:
                    raise RuntimeError('Unexpected album contents')
                if any(int(row['user_id']) not in [media.ADMIN_ID, album['ownerId']] for row in tracks):
                    raise RuntimeError('Track ownership changed')
                snapshot.append({'album': current, 'tracks': tracks})
                cursor.execute("UPDATE tingshu_album.album_info SET user_id=%s,is_open='1',update_time=NOW() WHERE id=%s", (album['ownerId'], album['id']))
                cursor.execute("UPDATE tingshu_album.track_info SET user_id=%s,is_open='1',update_time=NOW() WHERE album_id=%s", (str(album['ownerId']), album['id']))
            if not (media.DIRECTORY / 'before-publication.json').exists():
                save(media.DIRECTORY / 'before-publication.json', snapshot)
            conn.commit()
            state['published'] = True
            media.persist(state)
    except Exception:
        conn.rollback()
        raise
    finally:
        conn.close()


def publish_subtitles(state):
    os.environ['BOOKWORM_DEMO_TOKEN'] = media.TOKEN
    shared.ACTOR_ID = media.ADMIN_ID
    conn = connection()
    try:
        with conn.cursor() as cursor:
            ids = [row['trackId'] for row in state['songs'].values()]
            cursor.execute(f'SELECT * FROM tingshu_album.track_info WHERE id IN ({",".join(["%s"] * len(ids))})', ids)
            tracks = {row['id']: row for row in cursor.fetchall()}
    finally:
        conn.close()
    completed = 0
    for album in state['albums'].values():
        selected = [row for row in state['songs'].values() if state['albums'][f'{row["ownerSlot"]}:{row["group"]}']['id'] == album['id']]
        shared.buy_album(album['id'], [{'id': row['trackId']} for row in selected], album)
        for row in selected:
            track = tracks[row['trackId']]
            if str(track['media_file_id']) != str(row['mediaFileId']):
                raise RuntimeError('Imported media version changed')
            analysis = json.loads((media.DIRECTORY / 'analysis' / f'{row["sha256"]}.json').read_text(encoding='utf-8'))
            duration = shared.duration_ms(track['media_duration'])
            if abs(duration - analysis['durationMs']) > 2000:
                raise RuntimeError('Cloud and local audio duration differ')
            analysis['durationMs'] = duration
            analysis['cueTimesMs'] = [value for value in analysis['cueTimesMs'] if value < duration - 100]
            result = shared.process(track, {str(track['media_file_id']): analysis}, media.DIRECTORY / 'subtitles')
            if not result.get('published'):
                raise RuntimeError('Subtitle publication was not confirmed')
            row['subtitlesPublished'] = True
            media.persist(state)
            completed += 1
            print(json.dumps({'phase': 'subtitles', 'completed': completed, 'total': len(state['songs'])}), flush=True)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--playlist', type=int, required=True)
    parser.add_argument('--apply', action='store_true')
    parser.add_argument('--prepare', action='store_true')
    args = parser.parse_args()
    if args.playlist <= 0:
        raise RuntimeError('Playlist ID must be positive')
    if not args.apply and not args.prepare:
        print('Use --prepare for local analysis or --apply for media upload, account assignment, subtitles and indexing.')
        return
    directory = PRIVATE / f'playlist-{args.playlist}'
    media.DIRECTORY = directory / 'import'
    media.STATE_PATH = media.DIRECTORY / 'manifest.json'
    media.BATCH = f'playlist_{args.playlist}'
    for target in [media.DIRECTORY, media.DIRECTORY / 'analysis', media.DIRECTORY / 'subtitles']:
        target.mkdir(parents=True, exist_ok=True)
    state = prepare(args.playlist, directory)
    if not args.apply:
        return
    media.authenticate()
    infrastructure(state)
    create_albums(state)
    for album in state['albums'].values():
        media.ALBUM_LOCKS[album['id']] = threading.Lock()
    with ThreadPoolExecutor(max_workers=2) as pool:
        tasks = {pool.submit(media.import_one, row, state): row for row in state['songs'].values()}
        for index, future in enumerate(as_completed(tasks), 1):
            try:
                future.result()
            except Exception as failure:
                for task in tasks:
                    task.cancel()
                save(media.DIRECTORY / 'failure.json', {'songId': tasks[future]['id'], 'type': type(failure).__name__, 'reason': str(failure)[:180]})
                raise
            print(json.dumps({'phase': 'upload', 'completed': index, 'total': len(tasks)}), flush=True)
    publish(state)
    publish_subtitles(state)
    for album in state['albums'].values():
        media.api(f'/api/search/albumInfo/albumOnSale/{album["id"]}', payload={}, port=8541)
        album['indexed'] = True
        media.persist(state)
    media.api('/api/search/albumInfo/preRankingToCache', payload={}, port=8541)
    conn = connection()
    try:
        with conn.cursor() as cursor:
            cursor.execute('SELECT available_amount,total_pay_amount FROM tingshu_account.user_account WHERE user_id=%s', (media.ADMIN_ID,))
            after = cursor.fetchone()
            cursor.execute('SELECT COUNT(*) total FROM tingshu_order.order_info WHERE user_id=%s', (media.ADMIN_ID,))
            after['orderCount'] = cursor.fetchone()['total']
    finally:
        conn.close()
    result = {'playlist': args.playlist, 'owners': state['owners'], 'albums': len(state['albums']), 'tracks': len(state['songs']),
              'subtitlesPublished': sum(bool(row.get('subtitlesPublished')) for row in state['songs'].values()),
              'unavailable': state['unavailable'], 'newOrders': after['orderCount'] - state['accountBefore']['orderCount'],
              'recordedExpense': after['total_pay_amount'] - Decimal(str(state['accountBefore']['total_pay_amount'])),
              'availableAmount': after['available_amount']}
    save(media.DIRECTORY / 'summary.json', result)
    print(json.dumps(result, ensure_ascii=False, default=str), flush=True)


if __name__ == '__main__':
    sys.stdout.reconfigure(encoding='utf-8')
    main()
