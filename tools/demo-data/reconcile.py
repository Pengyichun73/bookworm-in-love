import argparse
import json
import sys

from seed import BATCH, PRIVATE, connection, mongo_payload, save


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--apply', action='store_true')
    args = parser.parse_args()
    if not args.apply:
        print('Use --apply to reconcile only this demo batch and regenerate its behavior manifest.')
        return
    manifest = json.loads((PRIVATE / 'manifest.json').read_text(encoding='utf-8'))
    if manifest['batch'] != BATCH:
        raise RuntimeError('Unexpected batch')
    conn = connection()
    try:
        with conn.cursor() as cursor:
            users = [person['id'] for person in manifest['users']]
            placeholders = ','.join(['%s']*len(users))
            cursor.execute(f"SELECT COUNT(*) AS total FROM tingshu_user.user_info WHERE id IN ({placeholders}) AND username LIKE %s", users+[BATCH+'_%'])
            if cursor.fetchone()['total'] != len(users):
                raise RuntimeError('Demo account ownership differs from manifest')
            cursor.execute("UPDATE tingshu_user.user_paid_track p JOIN tingshu_order.order_info o ON o.order_no=p.order_no AND o.user_id=p.user_id "
                           "JOIN tingshu_album.album_info a ON a.id=p.album_id JOIN tingshu_album.track_info current_track ON current_track.id=p.track_id "
                           "JOIN (SELECT t.album_id,MIN(t.id) AS paid_id FROM tingshu_album.track_info t JOIN tingshu_album.album_info a ON a.id=t.album_id "
                           "WHERE t.is_deleted=0 AND t.status='0501' AND t.is_open='1' AND t.order_num>COALESCE(a.tracks_for_free,0) GROUP BY t.album_id) valid ON valid.album_id=p.album_id "
                           f"SET p.track_id=valid.paid_id WHERE p.user_id IN ({placeholders}) AND o.order_no LIKE 'DEMO261205%%' AND current_track.order_num<=COALESCE(a.tracks_for_free,0)", users)
            repaired = cursor.rowcount
            cursor.execute("UPDATE tingshu_order.order_detail d JOIN tingshu_order.order_info o ON o.id=d.order_id "
                           "JOIN tingshu_user.user_paid_track p ON p.order_no=o.order_no AND p.user_id=o.user_id "
                           "JOIN tingshu_album.track_info t ON t.id=p.track_id "
                           f"SET d.item_id=p.track_id,d.item_name=t.track_title WHERE o.user_id IN ({placeholders}) AND o.order_no LIKE 'DEMO261205%%' AND o.item_type='1002'", users)
        conn.commit()
    finally:
        conn.close()
    payload = mongo_payload(manifest, refresh=True)
    save(PRIVATE / 'reconciliation.json', {'repairedTrialPurchases': repaired, 'behaviorRecords': sum(map(len, payload.values())),
                                         'scope': 'synthetic batch only; original accounts and orders preserved'})
    print(json.dumps({'repairedTrialPurchases': repaired, 'behaviorRecordsPrepared': sum(map(len, payload.values()))}))


if __name__ == '__main__':
    sys.stdout.reconfigure(encoding='utf-8')
    main()
