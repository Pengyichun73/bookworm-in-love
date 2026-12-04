import copy
import json
import socket
import time
from concurrent.futures import ThreadPoolExecutor
from decimal import Decimal
from pathlib import Path

import pymysql
import requests

PROJECT = Path(__file__).resolve().parents[2]
PRIVATE = PROJECT / 'frontend/.design/cloud-deployment'
OUTPUT = PRIVATE / 'paid-access-20261205'
OUTPUT.mkdir(exist_ok=True)
ACTORS = json.loads((PRIVATE / 'balance-acceptance/state.json').read_text(encoding='utf-8'))
ENV = dict(line.split('=', 1) for line in (PRIVATE / '.env').read_text(encoding='utf-8-sig').splitlines() if '=' in line and not line.lstrip().startswith('#'))
SESSION = requests.Session()
SESSION.trust_env = False
REPORT_PATH = OUTPUT / 'report.json'
REPORT = json.loads(REPORT_PATH.read_text(encoding='utf-8')) if REPORT_PATH.exists() else []
STATE_PATH = OUTPUT / 'state.json'
STATE = json.loads(STATE_PATH.read_text(encoding='utf-8')) if STATE_PATH.exists() else {'albums': {}, 'orders': {}}


def sql(query, args=(), write=False):
    connection = pymysql.connect(host='127.0.0.1', port=13307, user='root', password=ENV['MYSQL_ROOT_PASSWORD'].strip().strip('"').strip("'"),
                                 charset='utf8mb4', cursorclass=pymysql.cursors.DictCursor)
    try:
        with connection.cursor() as cursor:
            cursor.execute(query, args)
            rows = cursor.fetchall()
            inserted = cursor.lastrowid
        if write:
            connection.commit()
        return inserted if write else rows
    finally:
        connection.close()


def save():
    STATE_PATH.write_text(json.dumps(STATE, ensure_ascii=False, indent=2), encoding='utf-8')


def check(name, condition, detail=None):
    REPORT.append({'case': name, 'passed': bool(condition), 'detail': detail})
    (OUTPUT / 'report.json').write_text(json.dumps(REPORT, ensure_ascii=False, indent=2, default=str), encoding='utf-8')
    print(json.dumps(REPORT[-1], ensure_ascii=False, default=str), flush=True)
    if not condition:
        raise RuntimeError(name)


def api(path, actor=None, payload=None):
    headers = {'token': ACTORS[actor]['token']} if actor else {}
    return SESSION.request('POST' if payload is not None else 'GET', 'http://127.0.0.1:8500' + path,
                           headers=headers, json=payload, timeout=60).json()


def data(path, actor=None, payload=None):
    result = api(path, actor, payload)
    if result.get('code') != 200:
        raise RuntimeError(f"{path}: code={result.get('code')} message={result.get('message')}")
    return result['data']


def setup():
    for actor in ('admin', 'creator', 'other', 'buyer'):
        current = api('/api/user/auth/me', actor)
        if current.get('code') == 401:
            config = json.loads((PRIVATE / 'java/service-user/spring-application.json').read_text(encoding='utf-8-sig'))
            open_id = sql('SELECT wx_open_id FROM tingshu_user.user_info WHERE id=%s', (ACTORS[actor]['userId'],))[0]['wx_open_id']
            with socket.create_connection((config['spring.data.redis.host'], int(config['spring.data.redis.port'])), timeout=5) as connection:
                stream = connection.makefile('rb')
                def command(*parts):
                    payload = b'*' + str(len(parts)).encode() + b'\r\n'
                    for part in parts:
                        encoded = str(part).encode()
                        payload += b'$' + str(len(encoded)).encode() + b'\r\n' + encoded + b'\r\n'
                    connection.sendall(payload)
                    line = stream.readline()
                    if line.startswith(b'+'):
                        return line[1:-2].decode()
                    if line.startswith(b'$') and int(line[1:-2]) >= 0:
                        length = int(line[1:-2])
                        result = stream.read(length).decode()
                        stream.read(2)
                        return result
                    return None
                if command('AUTH', config['spring.data.redis.password']) != 'OK':
                    raise RuntimeError('Existing test session store unavailable')
                token = command('GET', 'user:login:' + open_id)
                if not token:
                    raise RuntimeError('Test account requires a fresh browser login')
                ACTORS[actor]['token'] = token
        profile = data('/api/user/auth/me', actor)
        check('session_' + actor, profile['id'] == ACTORS[actor]['userId'])
    if STATE['albums']:
        return
    owner = ACTORS['creator']['userId']
    variants = [('free', '0101', '0202', '0.00', 0, '1', '0301'),
                ('album', '0103', '0202', '6.40', 1, '1', '0301'),
                ('single', '0103', '0201', '1.25', 1, '1', '0301'),
                ('vip_album', '0102', '0202', '4.20', 1, '1', '0301'),
                ('vip_single', '0102', '0201', '0.85', 0, '1', '0301'),
                ('private', '0103', '0202', '2.00', 0, '0', '0301'),
                ('rejected', '0103', '0202', '2.00', 0, '1', '0302')]
    for kind, pay_type, price_type, price, free, opened, status in variants:
        album_id = sql("INSERT INTO tingshu_album.album_info(user_id,album_title,category3_id,album_intro,cover_url,include_track_count,is_finished,estimated_track_count,pay_type,price_type,price,discount,vip_discount,tracks_for_free,seconds_for_free,is_open,status) SELECT %s,%s,category3_id,'收费与收听权限专用验收；复用CC0短音频',cover_url,3,'1',3,%s,%s,%s,-1,-1,%s,0,%s,%s FROM tingshu_album.album_info WHERE id=1599",
                       (owner, '权限验收_20261205_' + kind, pay_type, price_type, price, free, opened, status), True)
        tracks = []
        for position in range(1, 4):
            track_id = sql("INSERT INTO tingshu_album.track_info(user_id,album_id,track_title,order_num,track_intro,cover_url,media_duration,media_file_id,media_url,media_size,media_type,source,is_open,status) SELECT %s,%s,%s,%s,'CC0验收音频',cover_url,media_duration,media_file_id,media_url,media_size,media_type,source,'1','0501' FROM tingshu_album.track_info WHERE id=51947",
                           (owner, album_id, '权限验收_' + kind + '_' + str(position), position), True)
            tracks.append(track_id)
            for stat_type in ('0701', '0702', '0703', '0704'):
                sql('INSERT INTO tingshu_album.track_stat(track_id,stat_type,stat_num) VALUES (%s,%s,0)', (track_id, stat_type), True)
        for stat_type in ('0401', '0402', '0403', '0404'):
            sql('INSERT INTO tingshu_album.album_stat(album_id,stat_type,stat_num) VALUES (%s,%s,0)', (album_id, stat_type), True)
        STATE['albums'][kind] = {'id': album_id, 'tracks': tracks}
        save()
    free_album = STATE['albums']['free']['id']
    for kind, opened, status in [('hidden', '0', '0501'), ('rejected', '1', '0502')]:
        track_id = sql("INSERT INTO tingshu_album.track_info(user_id,album_id,track_title,order_num,cover_url,media_duration,media_file_id,media_url,media_size,media_type,source,is_open,status) SELECT %s,%s,%s,%s,cover_url,media_duration,media_file_id,media_url,media_size,media_type,source,%s,%s FROM tingshu_album.track_info WHERE id=51947",
                       (owner, free_album, '权限验收_' + kind, 4 if kind == 'hidden' else 5, opened, status), True)
        for stat_type in ('0701', '0702', '0703', '0704'):
            sql('INSERT INTO tingshu_album.track_stat(track_id,stat_type,stat_num) VALUES (%s,%s,0)', (track_id, stat_type), True)
        STATE[kind + 'Track'] = track_id
        save()
    sql('UPDATE tingshu_album.album_info SET include_track_count=5 WHERE id=%s', (free_album,), True)


def chapters(kind, actor=None):
    return data(f"/api/album/trackInfo/findAlbumTrackPage/{STATE['albums'][kind]['id']}/1/100", actor)['records']


def play(track_id, actor=None):
    return api(f'/api/album/trackInfo/play/{track_id}', actor)


def buy(kind, position=None):
    fixture = STATE['albums'][kind]
    single = position is not None
    item_id = fixture['tracks'][position] if single else fixture['id']
    key = kind + (str(position) if single else '')
    if key in STATE['orders']:
        return STATE['orders'][key]
    quote = data('/api/order/orderInfo/trade', 'admin', {'itemType': '1002' if single else '1001', 'itemId': item_id, 'trackCount': 0})
    quote['payWay'] = '1103'
    before = sql('SELECT available_amount,total_pay_amount FROM tingshu_account.user_account WHERE user_id=%s', (ACTORS['admin']['userId'],))[0]
    with ThreadPoolExecutor(max_workers=3) as workers:
        submissions = list(workers.map(lambda _: data('/api/order/orderInfo/submitOrder', 'admin', quote), range(3)))
    result = submissions[0]
    order_no = result['orderNo']
    check('concurrent_quote_once_' + key, len({item['orderNo'] for item in submissions}) == 1)
    STATE['orders'][key] = order_no
    save()
    duplicate = data('/api/order/orderInfo/submitOrder', 'admin', quote)
    check('same_quote_once_' + key, duplicate['orderNo'] == order_no)
    for attempt in range(30):
        if data('/api/order/orderInfo/balanceStatus/' + order_no, 'admin')['fulfillmentStatus'] == 'completed':
            break
        time.sleep(1)
    else:
        check('fulfillment_' + key, False)
    after = sql('SELECT available_amount,total_pay_amount FROM tingshu_account.user_account WHERE user_id=%s', (ACTORS['admin']['userId'],))[0]
    check('unlimited_balance_unchanged_' + key, before['available_amount'] == after['available_amount'])
    check('spend_total_' + key, after['total_pay_amount'] - before['total_pay_amount'] == Decimal(str(quote['orderAmount'])))
    payments = sql('SELECT amount,unlimited FROM tingshu_account.balance_payment WHERE order_no=%s', (order_no,))
    ledger = sql("SELECT amount FROM tingshu_account.user_account_detail WHERE order_no=%s AND trade_type='1204'", (order_no,))
    check('ledger_once_' + key, len(payments) == len(ledger) == 1 and payments[0]['unlimited'] == 1 and payments[0]['amount'] == ledger[0]['amount'] == Decimal(str(quote['orderAmount'])))
    return order_no


def verify_insufficient():
    quote = data('/api/order/orderInfo/trade', 'other', {'itemType': '1001', 'itemId': STATE['albums']['album']['id']})
    quote['payWay'] = '1103'
    other_id = ACTORS['other']['userId']
    before_orders = sql('SELECT COUNT(*) count FROM tingshu_order.order_info WHERE user_id=%s', (other_id,))[0]['count']
    before_ledger = sql('SELECT COUNT(*) count FROM tingshu_account.user_account_detail WHERE user_id=%s', (other_id,))[0]['count']
    check('ordinary_insufficient_balance', api('/api/order/orderInfo/submitOrder', 'other', quote)['code'] == 409)
    after_orders = sql('SELECT COUNT(*) count FROM tingshu_order.order_info WHERE user_id=%s', (other_id,))[0]['count']
    after_ledger = sql('SELECT COUNT(*) count FROM tingshu_account.user_account_detail WHERE user_id=%s', (other_id,))[0]['count']
    check('insufficient_payment_rollback', before_orders == after_orders and before_ledger == after_ledger)


def run():
    setup()
    check('admin_unlimited', data('/api/account/userAccount/summary', 'admin')['unlimited'] is True)
    check('anonymous_free', all(item['playable'] and item['accessState'] == 'FREE' for item in chapters('free')))
    check('public_directory_restrictions', len(chapters('free')) == 3)
    for name in ('hiddenTrack', 'rejectedTrack'):
        check('public_play_reject_' + name, play(STATE[name])['code'] != 200)
        check('admin_preview_' + name, play(STATE[name], 'admin')['code'] == 200)
    check('manager_directory_preview', len(chapters('free', 'admin')) == 5)
    for kind in ('private', 'rejected'):
        album_id = STATE['albums'][kind]['id']
        check('anonymous_album_' + kind, api(f'/api/search/albumInfo/{album_id}')['code'] != 200)
        check('anonymous_directory_' + kind, api(f'/api/album/trackInfo/findAlbumTrackPage/{album_id}/1/20')['code'] != 200)
        check('owner_preview_' + kind, play(STATE['albums'][kind]['tracks'][0], 'creator')['code'] == 200)
        check('reject_quote_' + kind, api('/api/order/orderInfo/trade', 'admin', {'itemType': '1001', 'itemId': album_id})['code'] != 200)
    for kind in ('album', 'single', 'vip_album'):
        rows = chapters(kind)
        check('configured_preview_' + kind, rows[0]['accessState'] == 'PREVIEW' and rows[0]['playable'] and not rows[1]['playable'])
        check('ordinary_locked_' + kind, not chapters(kind, 'other')[1]['playable'])
    vip_id = ACTORS['buyer']['userId']
    original = sql('SELECT is_vip,vip_expire_time FROM tingshu_user.user_info WHERE id=%s', (vip_id,))[0]
    try:
        sql('UPDATE tingshu_user.user_info SET is_vip=1,vip_expire_time=DATE_ADD(NOW(),INTERVAL 1 DAY) WHERE id=%s', (vip_id,), True)
        for kind in ('vip_album', 'vip_single'):
            check('vip_free_' + kind, chapters(kind, 'buyer')[1]['accessState'] == 'VIP_FREE' and play(STATE['albums'][kind]['tracks'][1], 'buyer')['code'] == 200)
        check('vip_not_paid_bypass', not chapters('album', 'buyer')[1]['playable'])
        sql('UPDATE tingshu_user.user_info SET vip_expire_time=DATE_SUB(NOW(),INTERVAL 1 DAY) WHERE id=%s', (vip_id,), True)
        check('expired_vip_locked', not chapters('vip_album', 'buyer')[1]['playable'] and play(STATE['albums']['vip_album']['tracks'][1], 'buyer')['code'] == 403)
    finally:
        sql('UPDATE tingshu_user.user_info SET is_vip=%s,vip_expire_time=%s WHERE id=%s', (original['is_vip'], original['vip_expire_time'], vip_id), True)
    stale_cases = [('single', '1002', STATE['albums']['single']['tracks'][2])]
    if 'album' not in STATE['orders']:
        stale_cases.append(('album', '1001', STATE['albums']['album']['id']))
    for kind, item_type, item_id in stale_cases:
        quote = data('/api/order/orderInfo/trade', 'admin', {'itemType': item_type, 'itemId': item_id, 'trackCount': 0})
        quote['payWay'] = '1103'
        table = 'album_info' if kind == 'album' else 'track_info'
        try:
            sql(f'UPDATE tingshu_album.{table} SET is_open=0 WHERE id=%s', (item_id,), True)
            check('stale_quote_rejected_' + kind, api('/api/order/orderInfo/submitOrder', 'admin', quote)['code'] != 200)
        finally:
            sql(f'UPDATE tingshu_album.{table} SET is_open=1 WHERE id=%s', (item_id,), True)
    for kind in ('free', 'album', 'single', 'vip_album', 'vip_single'):
        check('es_index_' + kind, api(f"/api/search/albumInfo/albumOnSale/{STATE['albums'][kind]['id']}", 'admin', {})['code'] == 200)
    for kind in ('private', 'rejected'):
        check('es_reject_' + kind, api(f"/api/search/albumInfo/albumOnSale/{STATE['albums'][kind]['id']}", 'admin', {})['code'] != 200)
    time.sleep(2)
    found = data('/api/search/albumInfo', payload={'keyword': '权限验收_20261205', 'pageNo': 1, 'pageSize': 100})
    indexed = {item['id'] for item in found['list']}
    check('es_fixture_visibility', {STATE['albums'][kind]['id'] for kind in ('free', 'album', 'single', 'vip_album', 'vip_single')}.issubset(indexed)
          and not {STATE['albums'][kind]['id'] for kind in ('private', 'rejected')}.intersection(indexed))
    for kind, position in [('album', None), ('single', 1), ('vip_album', None), ('vip_single', 1)]:
        index = 1
        if kind + (str(position) if position is not None else '') not in STATE['orders']:
            check('admin_pay_required_' + kind, play(STATE['albums'][kind]['tracks'][index], 'admin')['code'] == 403)
        buy(kind, position)
        check('purchased_play_' + kind, play(STATE['albums'][kind]['tracks'][index], 'admin')['code'] == 200)
        check('purchased_badge_' + kind, chapters(kind, 'admin')[index]['accessState'] == 'PURCHASED')
        if position is not None:
            check('other_single_locked_' + kind, play(STATE['albums'][kind]['tracks'][2], 'admin')['code'] == 403)
    mine = data('/api/user/userInfo/purchases/1/100', 'admin')
    check('my_purchases_recorded', set(STATE['orders'].values()).issubset({row['orderNo'] for row in mine['records']}))
    other = data('/api/user/userInfo/purchases/1/100', 'other')
    check('my_purchases_isolated', not set(STATE['orders'].values()).intersection({row['orderNo'] for row in other['records']}))
    check('purchases_bad_page', api('/api/user/userInfo/purchases/0/20', 'admin')['code'] == 400)
    for key, order_no in STATE['orders'].items():
        saved_order = data('/api/order/orderInfo/getOrderInfo/' + order_no, 'admin')
        check('saved_paid_order_' + key, saved_order['orderStatus'] == '0902' and saved_order['payWay'] == '1103')
        check('order_access_isolated_' + key, api('/api/order/orderInfo/getOrderInfo/' + order_no, 'other')['code'] != 200)
        count = sql("SELECT COUNT(*) AS count FROM tingshu_account.user_account_detail WHERE order_no=%s AND trade_type='1204'", (order_no,))[0]['count']
        check('saved_ledger_once_' + key, count == 1)
    verify_insufficient()
    media = data(f"/api/album/trackInfo/play/{STATE['albums']['album']['tracks'][1]}", 'admin')['mediaUrl']
    with SESSION.get(media, headers={'Range': 'bytes=0-1023'}, stream=True, timeout=30) as response:
        chunk = next(response.iter_content(1024), b'')
        check('real_audio_bytes', response.status_code in (200, 206) and bool(chunk) and 'audio' in response.headers.get('Content-Type', ''), {'status': response.status_code, 'bytesRead': len(chunk)})


if __name__ == '__main__':
    run()
