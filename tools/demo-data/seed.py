import argparse
import base64
import collections
import datetime as dt
import gzip
import hashlib
import json
import os
from pathlib import Path
import random
import secrets
import subprocess
import sys

import pymysql

ROOT = Path(__file__).resolve().parents[2]
PRIVATE = Path(__file__).resolve().parent / '.private'
BATCH = 'demo_261205'
NOW = dt.datetime.now(dt.timezone(dt.timedelta(hours=8))).replace(tzinfo=None)


def save(path, value):
    temporary = path.with_suffix(path.suffix + '.tmp')
    temporary.write_text(json.dumps(value, ensure_ascii=False, indent=2, default=str), encoding='utf-8')
    temporary.replace(path)


def connection():
    config = ROOT / 'frontend/.design/cloud-deployment/.env'
    env = dict(line.split('=', 1) for line in config.read_text(encoding='utf-8-sig').splitlines()
               if '=' in line and not line.lstrip().startswith('#'))
    return pymysql.connect(host='127.0.0.1', port=13307, user='root',
                           password=env['MYSQL_ROOT_PASSWORD'].strip().strip('"').strip("'"),
                           charset='utf8mb4', cursorclass=pymysql.cursors.DictCursor)


def validate_manifest(manifest):
    if manifest.get('batch') != BATCH or not manifest.get('relationalComplete'):
        raise RuntimeError('Expected the completed local demo batch')
    identities = [person['id'] for person in manifest['users']]
    if not identities or len(set(identities)) != len(identities):
        raise RuntimeError('Invalid demo identity manifest')
    conn = connection()
    try:
        with conn.cursor() as cursor:
            cursor.execute(f"SELECT COUNT(*) AS total FROM tingshu_user.user_info WHERE id IN ({','.join(['%s']*len(identities))}) AND username LIKE %s ESCAPE '!'",
                           identities+[BATCH.replace('_', '!_')+'!_%'])
            if cursor.fetchone()['total'] != len(identities):
                raise RuntimeError('Demo ownership changed; original accounts were not modified')
    finally:
        conn.close()


def source_media(cursor):
    imported = json.loads((ROOT / 'downloads/netease/manifests/platform-import-30.json').read_text(encoding='utf-8'))
    selected = json.loads((ROOT / 'downloads/netease/manifests/selected-30.json').read_text(encoding='utf-8'))
    selected = {str(song['id']): song for song in selected['songs']}
    sources = []
    for identity, item in imported['songs'].items():
        if not item.get('confirmed'):
            continue
        local = Path(selected[identity]['path'])
        if not local.is_file():
            continue
        with local.open('rb') as stream:
            if hashlib.file_digest(stream, 'sha256').hexdigest() != item['sha256']:
                raise RuntimeError('Local media hash differs from imported media')
        cursor.execute('SELECT * FROM tingshu_album.track_info WHERE id=%s AND is_deleted=0', (item['trackId'],))
        track = cursor.fetchone()
        if not track or str(track['media_file_id']) != str(item['mediaFileId']) or not track['media_url']:
            raise RuntimeError('Imported media reference changed')
        sources.append({'track': track, 'path': str(local), 'sha256': item['sha256']})
    if not sources:
        raise RuntimeError('No verified local media available')
    return sources


def insert(cursor, table, values):
    keys = list(values)
    cursor.execute(f"INSERT INTO {table} ({','.join('`'+key+'`' for key in keys)}) VALUES ({','.join(['%s']*len(keys))})",
                   tuple(values[key] for key in keys))
    return cursor.lastrowid


def password_hash(password):
    salt = secrets.token_bytes(16)
    digest = hashlib.pbkdf2_hmac('sha256', password.encode(), salt, 120000, 32)
    return 'pbkdf2$120000$' + base64.b64encode(salt).decode() + '$' + base64.b64encode(digest).decode()


def relational(users, album_count, tracks_per_album):
    manifest_path = PRIVATE / 'manifest.json'
    if manifest_path.exists():
        manifest = json.loads(manifest_path.read_text(encoding='utf-8'))
        if manifest.get('relationalComplete'):
            return manifest
    conn = connection()
    rng = random.Random(261205)
    manifest = {'batch': BATCH, 'relationalComplete': False, 'users': [], 'albums': [], 'tracks': [], 'orders': [], 'sources': []}
    try:
        with conn.cursor() as cursor:
            cursor.execute("SELECT GET_LOCK('bookworm_demo_seed',0) AS acquired")
            if cursor.fetchone()['acquired'] != 1:
                raise RuntimeError('Another seed operation is active')
            cursor.execute('SELECT COUNT(*) AS total FROM tingshu_user.user_info WHERE username LIKE %s', (BATCH + '_%',))
            if cursor.fetchone()['total']:
                raise RuntimeError('Batch already exists without a completed manifest; reconcile before retrying')
            sources = source_media(cursor)
            manifest['sources'] = [{'trackId': source['track']['id'], 'mediaFileId': source['track']['media_file_id'],
                                    'path': source['path'], 'sha256': source['sha256']} for source in sources]
            tables = ['tingshu_user.user_info', 'tingshu_album.album_info', 'tingshu_album.track_info',
                      'tingshu_account.user_account', 'tingshu_order.order_info']
            before = {}
            for table in tables:
                cursor.execute(f'SELECT COUNT(*) AS total,MAX(id) AS maxId FROM {table}')
                before[table] = cursor.fetchone()
            with gzip.open(PRIVATE / 'before.json.gz', 'wt', encoding='utf-8') as stream:
                json.dump(before, stream, default=str)
            cursor.execute('SELECT id FROM tingshu_album.base_category3 WHERE is_deleted=0 ORDER BY id')
            categories = [row['id'] for row in cursor.fetchall()]
            cursor.execute('SELECT * FROM tingshu_user.vip_service_config WHERE is_deleted=0 ORDER BY id LIMIT 1')
            vip_plan = cursor.fetchone()
            if not vip_plan:
                raise RuntimeError('VIP catalog is empty')
            credentials = {}
            for index in range(users):
                account = f'{BATCH}_{index:04d}'
                password = secrets.token_urlsafe(15) + '9a'
                vip = index % 8 < 2
                created = NOW - dt.timedelta(days=120 - index % 100)
                nickname = ('演示创作者' if index < min(80, users) else '演示听众') + f'·{index+1:04d}'
                identity = insert(cursor, 'tingshu_user.user_info', {
                    'username': account, 'password': password_hash(password), 'wx_open_id': 'web:' + secrets.token_hex(16),
                    'nickname': nickname, 'avatar_url': '/avatars/listener-' + ['mint', 'amber', 'sky', 'coral', 'lilac', 'teal'][index % 6] + '.svg', 'intro': '演示环境合成账号，用于体验收听、书架与创作；不代表真实用户。',
                    'is_vip': int(vip), 'vip_expire_time': NOW + dt.timedelta(days=30*vip_plan['service_month']) if vip else None,
                    'status': '1', 'gender': 0, 'certification_type': 0, 'certification_status': 0,
                    'create_time': created, 'update_time': NOW, 'is_deleted': 0})
                manifest['users'].append({'id': identity, 'nickname': nickname, 'index': index, 'vip': vip})
                if index < 3:
                    credentials[str(identity)] = {'account': account, 'password': password, 'purpose': 'synthetic demo account'}
            save(PRIVATE / 'accounts.json', credentials)
            names = ['夜航来信', '晨间漫步', '山海之间', '慢慢听风', '城市回声', '雨夜书房', '午后留声', '星光电台']
            for index in range(album_count):
                owner = manifest['users'][index % min(80, users)]['id']
                source = sources[index % len(sources)]['track']
                pay_type = ['0101', '0102', '0103'][index % 3]
                draft = index % 20 == 19
                title = f'演示·{names[index % len(names)]} {index+1:03d}'
                album_id = insert(cursor, 'tingshu_album.album_info', {
                    'user_id': owner, 'album_title': title, 'category3_id': categories[index % len(categories)],
                    'album_intro': '【演示合集】合成的场景资料与经营数据；音频复用已导入媒资，嘟声字幕仅用于同步效果演示。',
                    'cover_url': source['cover_url'], 'include_track_count': tracks_per_album, 'is_finished': 1,
                    'estimated_track_count': tracks_per_album, 'album_rich_intro': '<p>演示环境合成合集，不是原作品的官方专辑。</p>',
                    'quality_score': 0, 'pay_type': pay_type, 'price_type': '0201' if index % 2 else '0202',
                    'price': '1.20' if index % 2 else '6.40', 'discount': -1, 'vip_discount': -1,
                    'tracks_for_free': 1 if pay_type != '0101' else 0, 'seconds_for_free': 0,
                    'is_open': '0' if draft else '1', 'status': '0302' if draft else '0301',
                    'create_time': NOW - dt.timedelta(days=index % 60), 'update_time': NOW, 'is_deleted': 0})
                album = {'id': album_id, 'owner': owner, 'title': title, 'payType': pay_type,
                         'priceType': '0201' if index % 2 else '0202', 'draft': draft, 'cover': source['cover_url']}
                manifest['albums'].append(album)
                for ordinal in range(tracks_per_album):
                    media = sources[(index * tracks_per_album + ordinal) % len(sources)]['track']
                    track_id = insert(cursor, 'tingshu_album.track_info', {
                        'user_id': owner, 'album_id': album_id, 'track_title': f'演示片段 {ordinal+1:02d} · {media["track_title"]}',
                        'order_num': ordinal + 1, 'track_intro': '演示条目，复用现有音频，字幕为原创嘟声节拍演示，非原歌词。',
                        'cover_url': media['cover_url'], 'media_duration': media['media_duration'] if not draft else 0,
                        'media_file_id': media['media_file_id'] if not draft else None, 'media_url': media['media_url'] if not draft else None,
                        'media_size': media['media_size'] if not draft else 0, 'media_type': media['media_type'],
                        'source': media['source'], 'is_open': '0' if draft else '1', 'status': '0502' if draft else '0501',
                        'create_time': NOW - dt.timedelta(days=index % 60), 'update_time': NOW, 'is_deleted': 0})
                    manifest['tracks'].append({'id': track_id, 'albumId': album_id, 'owner': owner, 'title': f'演示片段 {ordinal+1:02d} · {media["track_title"]}',
                                               'sourceTrackId': media['id'], 'duration': float(media['media_duration'] or 0),
                                               'mediaFileId': media['media_file_id'] if not draft else None})
            public_albums = [album for album in manifest['albums'] if not album['draft']]
            paid_albums = [album for album in public_albums if album['payType'] != '0101']
            for person in manifest['users']:
                spent = 0
                for ordinal, album in enumerate(rng.sample(paid_albums, min(2, len(paid_albums)))):
                    single = album['priceType'] == '0201'
                    album_tracks = [item for item in manifest['tracks'] if item['albumId'] == album['id'] and item['mediaFileId']]
                    track = album_tracks[1] if single else album_tracks[0]
                    amount = 120 if single else 640
                    spent += amount
                    order_no = f'DEMO261205{person["index"]:04d}{ordinal:02d}'
                    created = NOW - dt.timedelta(days=person['index'] % 25, minutes=ordinal * 10)
                    order_id = insert(cursor, 'tingshu_order.order_info', {'user_id': person['id'], 'order_title': album['title'],
                        'order_no': order_no, 'order_status': '0902', 'original_amount': amount/100, 'derate_amount': 0,
                        'order_amount': amount/100, 'item_type': '1002' if single else '1001', 'pay_way': '1103',
                        'create_time': created, 'update_time': created, 'is_deleted': 0})
                    insert(cursor, 'tingshu_order.order_detail', {'order_id': order_id, 'item_id': track['id'] if single else album['id'],
                        'item_name': track['title'] if single else album['title'], 'item_url': album['cover'], 'item_price': amount/100,
                        'create_time': created, 'update_time': created, 'is_deleted': 0})
                    rights = {'order_no': order_no, 'user_id': person['id'], 'album_id': album['id'],
                              'create_time': created, 'update_time': created, 'is_deleted': 0}
                    if single:
                        rights['track_id'] = track['id']
                    insert(cursor, 'tingshu_user.user_paid_track' if single else 'tingshu_user.user_paid_album', rights)
                    insert(cursor, 'tingshu_account.user_account_detail', {'user_id': person['id'], 'title': '演示余额消费 · '+album['title'],
                        'trade_type': '1204', 'amount': amount/100, 'order_no': order_no, 'create_time': created, 'update_time': created, 'is_deleted': 0})
                    insert(cursor, 'tingshu_account.balance_payment', {'order_no': order_no, 'user_id': person['id'],
                        'amount': amount/100, 'unlimited': 0, 'create_time': created})
                    manifest['orders'].append({'id': order_id, 'orderNo': order_no, 'userId': person['id'], 'albumId': album['id'], 'amountCents': amount})
                if person['vip']:
                    amount = int(vip_plan['discount_price'] * 100)
                    spent += amount
                    order_no = f'DEMO261205{person["index"]:04d}VIP'
                    order_id = insert(cursor, 'tingshu_order.order_info', {'user_id': person['id'], 'order_title': '演示会员 · '+vip_plan['name'],
                        'order_no': order_no, 'order_status': '0902', 'original_amount': amount/100, 'derate_amount': 0,
                        'order_amount': amount/100, 'item_type': '1003', 'pay_way': '1103', 'create_time': NOW, 'update_time': NOW, 'is_deleted': 0})
                    insert(cursor, 'tingshu_order.order_detail', {'order_id': order_id, 'item_id': vip_plan['id'], 'item_name': '演示会员 · '+vip_plan['name'],
                        'item_url': vip_plan['image_url'], 'item_price': amount/100, 'create_time': NOW, 'update_time': NOW, 'is_deleted': 0})
                    insert(cursor, 'tingshu_user.user_vip_service', {'order_no': order_no, 'user_id': person['id'], 'start_time': NOW,
                        'expire_time': NOW+dt.timedelta(days=30*vip_plan['service_month']), 'is_auto_renew': 0, 'create_time': NOW, 'update_time': NOW, 'is_deleted': 0})
                    insert(cursor, 'tingshu_account.user_account_detail', {'user_id': person['id'], 'title': '演示会员余额消费', 'trade_type': '1204',
                        'amount': amount/100, 'order_no': order_no, 'create_time': NOW, 'update_time': NOW, 'is_deleted': 0})
                    insert(cursor, 'tingshu_account.balance_payment', {'order_no': order_no, 'user_id': person['id'], 'amount': amount/100, 'unlimited': 0, 'create_time': NOW})
                insert(cursor, 'tingshu_account.user_account', {'user_id': person['id'], 'total_amount': (20000-spent)/100,
                    'lock_amount': 0, 'available_amount': (20000-spent)/100, 'total_income_amount': 200,
                    'total_pay_amount': spent/100, 'create_time': NOW-dt.timedelta(days=120), 'update_time': NOW, 'is_deleted': 0})
                insert(cursor, 'tingshu_account.user_account_detail', {'user_id': person['id'], 'title': '演示初始余额（非真实充值）',
                    'trade_type': '1201', 'amount': 200, 'order_no': f'DEMOINCOME{person["id"]}',
                    'create_time': NOW-dt.timedelta(days=120), 'update_time': NOW-dt.timedelta(days=120), 'is_deleted': 0})
            manifest['relationalComplete'] = True
            save(PRIVATE / 'pending-manifest.json', manifest)
            conn.commit()
            save(manifest_path, manifest)
            return manifest
    except BaseException:
        conn.rollback()
        raise
    finally:
        conn.close()


def reconcile_times(manifest):
    identities = [person['id'] for person in manifest['users']]
    placeholders = ','.join(['%s']*len(identities))
    conn = connection()
    try:
        with conn.cursor() as cursor:
            cursor.execute('UPDATE tingshu_order.order_info orders JOIN tingshu_user.user_info users ON users.id=orders.user_id '
                'JOIN tingshu_order.order_detail details ON details.order_id=orders.id '
                "LEFT JOIN tingshu_album.track_info tracks ON orders.item_type='1002' AND tracks.id=details.item_id "
                "LEFT JOIN tingshu_album.album_info albums ON albums.id=CASE WHEN orders.item_type='1001' THEN details.item_id ELSE tracks.album_id END "
                'SET orders.create_time=GREATEST(orders.create_time,users.create_time,COALESCE(albums.create_time,orders.create_time)), '
                f'orders.update_time=GREATEST(orders.update_time,orders.create_time) WHERE orders.user_id IN ({placeholders}) AND orders.order_no LIKE %s', identities+['DEMO261205%'])
            for table, reference in [('tingshu_order.order_detail', 'details.order_id=orders.id'),
                                     ('tingshu_account.user_account_detail', 'details.order_no=orders.order_no'),
                                     ('tingshu_user.user_paid_album', 'details.order_no=orders.order_no'),
                                     ('tingshu_user.user_paid_track', 'details.order_no=orders.order_no')]:
                cursor.execute(f'UPDATE {table} details JOIN tingshu_order.order_info orders ON {reference} '
                    f'SET details.create_time=orders.create_time,details.update_time=orders.update_time WHERE orders.user_id IN ({placeholders}) AND orders.order_no LIKE %s', identities+['DEMO261205%'])
            cursor.execute('UPDATE tingshu_account.balance_payment receipts JOIN tingshu_order.order_info orders ON orders.order_no=receipts.order_no '
                f'SET receipts.create_time=orders.create_time WHERE orders.user_id IN ({placeholders}) AND orders.order_no LIKE %s', identities+['DEMO261205%'])
            cursor.execute('UPDATE tingshu_account.user_account accounts JOIN tingshu_user.user_info users ON users.id=accounts.user_id '
                f'SET accounts.create_time=users.create_time WHERE users.id IN ({placeholders})', identities)
            cursor.execute('UPDATE tingshu_account.user_account_detail receipts JOIN tingshu_user.user_info users ON users.id=receipts.user_id '
                f"SET receipts.create_time=users.create_time,receipts.update_time=users.create_time WHERE users.id IN ({placeholders}) AND receipts.trade_type='1201' AND receipts.order_no LIKE %s", identities+['DEMOINCOME%'])
        conn.commit()
    finally:
        conn.close()


def mongo_payload(manifest, refresh=False):
    path = PRIVATE / 'mongo-payload.json'
    if path.exists() and not refresh:
        return json.loads(path.read_text(encoding='utf-8'))
    if refresh and path.exists():
        save(PRIVATE / 'mongo-previous.json', json.loads(path.read_text(encoding='utf-8')))
        manifest['statisticsPublished'] = False
        save(PRIVATE / 'manifest.json', manifest)
    rng = random.Random(261205)
    groups = collections.defaultdict(list)
    tracks = [track for track in manifest['tracks'] if track['mediaFileId']]
    albums = {album['id']: album for album in manifest['albums']}
    conn = connection()
    try:
        with conn.cursor() as cursor:
            identities = list(albums)
            cursor.execute(f'SELECT id,create_time FROM tingshu_album.album_info WHERE id IN ({",".join(["%s"]*len(identities))})', identities)
            published_at = {row['id']: row['create_time'] for row in cursor.fetchall()}
    finally:
        conn.close()
    if len(published_at) != len(albums):
        raise RuntimeError('A demo album is missing; behavior was not generated')
    tracks_by_album = collections.defaultdict(list)
    for track in tracks:
        tracks_by_album[track['albumId']].append(track['id'])
    trial_ids = {min(ids) for ids in tracks_by_album.values()}
    owned_albums, owned_tracks = collections.defaultdict(set), collections.defaultdict(set)
    for order in manifest['orders']:
        album = albums[order['albumId']]
        if album['priceType'] == '0202':
            owned_albums[order['userId']].add(album['id'])
        else:
            owned_tracks[order['userId']].add(sorted(tracks_by_album[album['id']])[1])
    for person in manifest['users']:
        identity = person['id']
        shard = identity % 100
        accessible = [track for track in tracks if albums[track['albumId']]['payType'] == '0101'
                      or person['vip'] and albums[track['albumId']]['payType'] == '0102'
                      or track['id'] in trial_ids or track['albumId'] in owned_albums[identity]
                      or track['id'] in owned_tracks[identity]]
        history_count = 0 if person['index'] % 50 == 49 else 8 + person['index'] * 17 % 49
        chosen = rng.sample(accessible, min(history_count, len(accessible)))
        for ordinal, track in enumerate(chosen):
            updated = max(published_at[track['albumId']], NOW - dt.timedelta(days=ordinal//4, minutes=ordinal*17+person['index']%60))
            key = hashlib.sha256(f'{BATCH}:history:{identity}:{track["id"]}'.encode()).hexdigest()[:24]
            groups[f'userListenProcess_{shard}'].append({'_id': key, 'userId': identity, 'albumId': track['albumId'],
                'trackId': track['id'], 'breakSecond': round(track['duration']*(ordinal%9+1)/10, 3), 'isShow': 1,
                'createTime': updated.isoformat()+'+08:00', 'updateTime': updated.isoformat()+'+08:00'})
        for track in chosen[:person['index'] * 7 % 25]:
            key = hashlib.sha256(f'{BATCH}:collect:{identity}:{track["id"]}'.encode()).hexdigest()[:24]
            groups[f'userCollect_{shard}'].append({'_id': key, 'userId': identity, 'trackId': track['id'], 'createTime': NOW.isoformat()+'+08:00'})
        for album_id in list(dict.fromkeys(track['albumId'] for track in chosen))[:person['index'] * 3 % 16]:
            key = hashlib.sha256(f'{BATCH}:subscribe:{identity}:{album_id}'.encode()).hexdigest()[:24]
            groups[f'userSubscribe_{shard}'].append({'_id': key, 'userId': identity, 'albumId': album_id, 'createTime': NOW.isoformat()+'+08:00'})
        for ordinal, track in enumerate(chosen[:person['index'] % 4]):
            key = hashlib.sha256(f'{BATCH}:comment:{identity}:{track["id"]}'.encode()).hexdigest()[:24]
            groups[f'comment_{track["albumId"]%100}'].append({'_id': key, 'userId': identity, 'albumId': track['albumId'],
                'trackId': track['id'], 'nickname': person['nickname'], 'avatarUrl': '/demo-avatar.svg',
                'content': ['【演示评论】适合通勤时慢慢听，进度记录很方便。', '【演示评论】封面和目录很清楚，期待更多内容。', '【演示评论】这一段的声音很有氛围，加入了书架。'][ordinal],
                'praiseCount': 0, 'albumCommentScore': 6+person['index']%5, 'replyCommentId': None,
                'createTime': max(published_at[track['albumId']], NOW-dt.timedelta(days=person['index']%20)).isoformat()+'+08:00'})
    payload = dict(groups)
    save(path, payload)
    (PRIVATE / 'mongo-seed.js').write_text(Path(__file__).with_name('mongo_seed.js').read_text(encoding='utf-8'), encoding='utf-8')
    return payload


def sync_stats(manifest, payload):
    if manifest.get('statisticsPublished'):
        return
    album_counts = collections.defaultdict(collections.Counter)
    scores = collections.defaultdict(list)
    track_counts = collections.defaultdict(collections.Counter)
    track_album = {track['id']: track['albumId'] for track in manifest['tracks']}
    for name, rows in payload.items():
        for row in rows:
            if name.startswith('userListenProcess_'):
                album_counts[row['albumId']]['0401'] += 1
                track_counts[row['trackId']]['0701'] += 1
            elif name.startswith('userSubscribe_'):
                album_counts[row['albumId']]['0402'] += 1
            elif name.startswith('userCollect_'):
                track_counts[row['trackId']]['0702'] += 1
            elif name.startswith('comment_'):
                album_counts[row['albumId']]['0404'] += 1
                track_counts[row['trackId']]['0704'] += 1
                scores[row['albumId']].append(row['albumCommentScore'])
    for order in manifest['orders']:
        album_counts[order['albumId']]['0403'] += 1
    conn = connection()
    try:
        with conn.cursor() as cursor:
            album_ids = [album['id'] for album in manifest['albums']]
            placeholders = ','.join(['%s']*len(album_ids))
            cursor.execute(f'SELECT album_id,COUNT(*) AS total FROM (SELECT album_id FROM tingshu_user.user_paid_album WHERE is_deleted=0 AND album_id IN ({placeholders}) UNION ALL SELECT album_id FROM tingshu_user.user_paid_track WHERE is_deleted=0 AND album_id IN ({placeholders})) purchases GROUP BY album_id', album_ids+album_ids)
            purchased = {row['album_id']: row['total'] for row in cursor.fetchall()}
            for identity in album_ids:
                album_counts[identity]['0403'] = purchased.get(identity, 0)
            for table, column, records in [('album_stat', 'album_id', manifest['albums']), ('track_stat', 'track_id', manifest['tracks'])]:
                record_ids = [record['id'] for record in records]
                for offset in range(0, len(record_ids), 400):
                    chunk = record_ids[offset:offset+400]
                    cursor.execute(f'DELETE FROM tingshu_album.{table} WHERE {column} IN ({",".join(["%s"]*len(chunk))})', chunk)
            cursor.executemany('INSERT INTO tingshu_album.album_stat(album_id,stat_type,stat_num,create_time,update_time,is_deleted) VALUES (%s,%s,%s,%s,%s,%s)',
                [(album['id'], kind, album_counts[album['id']][kind], NOW, NOW, 0) for album in manifest['albums'] for kind in ['0401','0402','0403','0404']])
            cursor.executemany('INSERT INTO tingshu_album.track_stat(track_id,stat_type,stat_num,create_time,update_time,is_deleted) VALUES (%s,%s,%s,%s,%s,%s)',
                [(track['id'], kind, track_counts[track['id']][kind], NOW, NOW, 0) for track in manifest['tracks'] for kind in ['0701','0702','0703','0704']])
            cases = ' '.join(['WHEN %s THEN %s']*len(album_ids))
            values = []
            for identity in album_ids:
                values.extend([identity, round(sum(scores[identity])/len(scores[identity]), 2) if scores[identity] else 0])
            cursor.execute(f'UPDATE tingshu_album.album_info SET quality_score=CASE id {cases} ELSE quality_score END WHERE id IN ({placeholders})', values+album_ids)
        conn.commit()
        manifest['statisticsPublished'] = True
        save(PRIVATE / 'manifest.json', manifest)
    finally:
        conn.close()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--apply', action='store_true')
    parser.add_argument('--users', type=int, default=1000)
    parser.add_argument('--albums', type=int, default=240)
    parser.add_argument('--tracks-per-album', type=int, default=6)
    parser.add_argument('--sync-stats', action='store_true')
    parser.add_argument('--refresh-behavior', action='store_true')
    args = parser.parse_args()
    if not 3 <= args.users <= 10000 or not 6 <= args.albums <= 1000 or not 2 <= args.tracks_per_album <= 30:
        raise SystemExit('Seed dimensions outside supported bounds')
    if not args.apply:
        print(json.dumps({'batch': BATCH, 'users': args.users, 'albums': args.albums, 'tracks': args.albums*args.tracks_per_album, 'write': False}))
        return
    PRIVATE.mkdir(parents=True, exist_ok=True)
    manifest = relational(args.users, args.albums, args.tracks_per_album)
    validate_manifest(manifest)
    reconcile_times(manifest)
    payload = mongo_payload(manifest, refresh=args.refresh_behavior)
    if args.sync_stats:
        if not (PRIVATE / 'mongo-import-result.json').is_file():
            raise RuntimeError('Mongo import receipt required before publishing statistics')
        sync_stats(manifest, payload)
    print(json.dumps({'batch': BATCH, 'users': len(manifest['users']), 'albums': len(manifest['albums']),
                      'tracks': len(manifest['tracks']), 'orders': len(manifest['orders']),
                      'mongoRecordsPrepared': sum(map(len, payload.values())), 'mongoImported': False}))


if __name__ == '__main__':
    sys.stdout.reconfigure(encoding='utf-8')
    main()
