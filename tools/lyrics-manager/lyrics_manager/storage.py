import contextlib
import hashlib
import json
import os
import sqlite3
import time
from pathlib import Path

from .errors import LyricError


@contextlib.contextmanager
def workspace_lock(directory):
    directory = Path(directory)
    directory.mkdir(parents=True, exist_ok=True, mode=0o700)
    with (directory / 'manager.lock').open('a+b') as lock:
        if lock.tell() == 0:
            lock.write(b'1')
            lock.flush()
        lock.seek(0)
        try:
            if os.name == 'nt':
                import msvcrt
                msvcrt.locking(lock.fileno(), msvcrt.LK_NBLCK, 1)
            else:
                import fcntl
                fcntl.flock(lock.fileno(), fcntl.LOCK_EX | fcntl.LOCK_NB)
        except OSError as failure:
            raise LyricError('workspace_busy', '另一个歌词管理命令正在操作此工作区') from failure
        try:
            yield
        finally:
            lock.seek(0)
            if os.name == 'nt':
                msvcrt.locking(lock.fileno(), msvcrt.LK_UNLCK, 1)
            else:
                fcntl.flock(lock.fileno(), fcntl.LOCK_UN)


class Store:
    def __init__(self, config):
        self.owner_id = config.owner_id
        self.path = config.workspace / 'lyrics.sqlite3'
        self.connection = sqlite3.connect(self.path, timeout=5)
        self.connection.row_factory = sqlite3.Row
        self.connection.executescript('''
            CREATE TABLE IF NOT EXISTS items (
                id TEXT PRIMARY KEY, owner_id INTEGER NOT NULL, track_id INTEGER,
                state TEXT NOT NULL, payload TEXT NOT NULL, revision_id INTEGER,
                attempts INTEGER NOT NULL DEFAULT 0, error_code TEXT,
                retryable INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS events (
                id INTEGER PRIMARY KEY AUTOINCREMENT, item_id TEXT, owner_id INTEGER NOT NULL,
                event TEXT NOT NULL, detail TEXT NOT NULL, created_at INTEGER NOT NULL
            );
        ''')
        for old_state, new_state in (('submitting', 'submission_unknown'), ('approving', 'approval_unknown')):
            self.connection.execute('UPDATE items SET state=?,updated_at=? WHERE owner_id=? AND state=?',
                                    (new_state, int(time.time()), self.owner_id, old_state))
        self.connection.commit()

    def close(self):
        self.connection.close()

    def event(self, identity, event, detail=None):
        self.connection.execute('INSERT INTO events(item_id,owner_id,event,detail,created_at) VALUES (?,?,?,?,?)',
                                (identity, self.owner_id, event, json.dumps(detail or {}, ensure_ascii=False), int(time.time())))
        self.connection.commit()

    def put(self, payload, state):
        digest = hashlib.sha256(json.dumps({'owner': self.owner_id, 'target': payload.get('target'), 'metadata': payload.get('metadata'),
                                'hash': payload.get('content_hash'), 'source': payload.get('source')},
                                ensure_ascii=False, sort_keys=True).encode('utf-8')).hexdigest()
        existing = self.connection.execute('SELECT id,state,payload FROM items WHERE id=? AND owner_id=?', (digest, self.owner_id)).fetchone()
        resolved = existing and existing['state'] == 'needs_review' and state == 'ready'
        if not existing:
            now = int(time.time())
            self.connection.execute('INSERT INTO items(id,owner_id,track_id,state,payload,created_at,updated_at) VALUES (?,?,?,?,?,?,?)',
                                    (digest, self.owner_id, (payload.get('target') or {}).get('track_id'), state,
                                     json.dumps(payload, ensure_ascii=False), now, now))
            self.connection.commit()
        elif resolved:
            self.connection.execute('UPDATE items SET state=?,payload=?,updated_at=? WHERE id=? AND owner_id=?',
                                    (state, json.dumps(payload, ensure_ascii=False), int(time.time()), digest, self.owner_id))
            self.connection.commit()
        self.event(digest, 'match_resolved' if resolved else 'duplicate_skipped' if existing else state)
        return digest, bool(existing)

    def get(self, identity):
        row = self.connection.execute('SELECT * FROM items WHERE id=? AND owner_id=?', (identity, self.owner_id)).fetchone()
        if row is None:
            raise LyricError('item_missing', '该任务不存在或不属于配置的个人账号')
        result = dict(row)
        result['payload'] = json.loads(result['payload'])
        return result

    def transition(self, identity, expected, state, revision_id=None, error=None, attempt=False):
        placeholders = ','.join('?' for _ in expected)
        cursor = self.connection.execute(f'UPDATE items SET state=?,revision_id=COALESCE(?,revision_id),error_code=?,retryable=?,attempts=attempts+?,updated_at=? WHERE id=? AND owner_id=? AND state IN ({placeholders})',
                                         (state, revision_id, error.code if error else None, int(error.retryable) if error else 0,
                                          int(attempt), int(time.time()), identity, self.owner_id, *expected))
        self.connection.commit()
        if cursor.rowcount != 1:
            raise LyricError('state_conflict', '任务状态已变化，未重复执行写操作')
        self.event(identity, state, {'error_code': error.code} if error else {})

    def items(self, state=None):
        query = 'SELECT id,track_id,state,revision_id,attempts,error_code,retryable,updated_at FROM items WHERE owner_id=?'
        args = [self.owner_id]
        if state:
            query += ' AND state=?'
            args.append(state)
        return [dict(row) for row in self.connection.execute(query + ' ORDER BY created_at,id', args)]

    def events(self, identity=None):
        query = 'SELECT item_id,event,detail,created_at FROM events WHERE owner_id=?'
        args = [self.owner_id]
        if identity:
            query += ' AND item_id=?'
            args.append(identity)
        return [dict(row) for row in self.connection.execute(query + ' ORDER BY id DESC LIMIT 500', args)]
