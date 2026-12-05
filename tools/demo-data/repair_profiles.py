import argparse
import datetime as dt
import json
import secrets

from seed import BATCH, PRIVATE, connection, insert, password_hash, save, validate_manifest


PRESETS = ['mint', 'amber', 'sky', 'coral', 'lilac', 'teal']


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--apply', action='store_true')
    args = parser.parse_args()
    manifest = json.loads((PRIVATE / 'manifest.json').read_text(encoding='utf-8'))
    validate_manifest(manifest)
    receipt = PRIVATE / 'creator-profile-repair.json'
    if receipt.exists():
        print('Profile data repair already completed; see the private receipt.')
        return
    conn = connection()
    try:
        with conn.cursor() as cursor:
            cursor.execute("SELECT GET_LOCK('bookworm_profile_repair',0) AS acquired")
            if cursor.fetchone()['acquired'] != 1:
                raise RuntimeError('Another profile repair is active')
            cursor.execute('SELECT a.id,a.user_id FROM tingshu_album.album_info a LEFT JOIN tingshu_user.user_info u '
                           'ON u.id=a.user_id WHERE u.id IS NULL AND a.is_deleted=0 ORDER BY a.id FOR UPDATE')
            albums = cursor.fetchall()
            print(json.dumps({'demoUsers': len(manifest['users']), 'albumsWithoutUser': len(albums), 'apply': args.apply}))
            if not args.apply:
                return
            cursor.execute('SELECT id,status,avatar_url FROM tingshu_user.user_info WHERE is_deleted=0 ORDER BY id FOR UPDATE')
            before_users = cursor.fetchall()
            album_ids = [album['id'] for album in albums]
            tracks = []
            if album_ids:
                marks = ','.join(['%s'] * len(album_ids))
                cursor.execute(f'SELECT id,album_id,user_id FROM tingshu_album.track_info WHERE album_id IN ({marks}) FOR UPDATE', album_ids)
                tracks = cursor.fetchall()
            save(PRIVATE / 'creator-profile-before.json', {'users': before_users, 'albums': albums, 'tracks': tracks})
            creators = []
            credentials = {}
            for old_owner in sorted(set(album['user_id'] for album in albums)):
                account = f'demo_archive_{old_owner}'
                cursor.execute('SELECT id FROM tingshu_user.user_info WHERE username=%s', (account,))
                if cursor.fetchone():
                    raise RuntimeError('Archive account already exists without a completed repair receipt')
                password = secrets.token_urlsafe(20) + '7a'
                identity = insert(cursor, 'tingshu_user.user_info', {
                    'username': account, 'password': password_hash(password), 'wx_open_id': 'web:' + secrets.token_hex(16),
                    'nickname': '历史内容整理·演示', 'avatar_url': '/avatars/listener-amber.svg',
                    'intro': '演示环境历史内容整理账号。仅用于补齐原缺失的归属关系，不代表原作者或版权归属。',
                    'is_vip': 0, 'status': '1', 'is_deleted': 0,
                })
                insert(cursor, 'tingshu_account.user_account', {'user_id': identity})
                owned = [album['id'] for album in albums if album['user_id'] == old_owner]
                marks = ','.join(['%s'] * len(owned))
                cursor.execute(f'UPDATE tingshu_album.album_info SET user_id=%s,update_time=NOW() WHERE id IN ({marks})', [identity] + owned)
                cursor.execute(f'UPDATE tingshu_album.track_info SET user_id=%s,update_time=NOW() WHERE album_id IN ({marks})', [str(identity)] + owned)
                creators.append({'id': identity, 'oldOwner': old_owner, 'albumIds': owned})
                credentials[str(identity)] = {'account': account, 'password': password, 'purpose': 'synthetic archive organizer'}
            updates = 0
            for person in manifest['users']:
                avatar = '/avatars/listener-' + PRESETS[person['index'] % len(PRESETS)] + '.svg'
                cursor.execute("UPDATE tingshu_user.user_info SET status=IF(status='0801','1',status),"
                               "avatar_url=IF(avatar_url IS NULL OR avatar_url IN ('','/demo-avatar.svg'),%s,avatar_url),update_time=NOW() "
                               "WHERE id=%s AND username LIKE %s AND is_deleted=0", (avatar, person['id'], BATCH + '_%'))
                updates += cursor.rowcount
            cursor.execute("UPDATE tingshu_user.user_info SET avatar_url='/avatars/listener-mint.svg',update_time=NOW() "
                           "WHERE is_deleted=0 AND status='1' AND (avatar_url IS NULL OR avatar_url='')")
            backfilled = cursor.rowcount
            result = {'creators': creators, 'reboundAlbums': len(albums), 'reboundTracks': len(tracks),
                      'normalizedDemoUsers': updates, 'emptyAvatarsBackfilled': backfilled,
                      'completedAt': dt.datetime.now(dt.timezone.utc).isoformat()}
            save(PRIVATE / 'archive-accounts.json', credentials)
            save(PRIVATE / 'creator-profile-pending.json', result)
            conn.commit()
            save(receipt, result)
            print(json.dumps(result))
    except Exception:
        conn.rollback()
        raise
    finally:
        conn.close()


if __name__ == '__main__':
    main()
