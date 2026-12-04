import json
import uuid

from .errors import LyricError
from .network import json_response, request


class PlatformClient:
    def __init__(self, config):
        self.config = config
        self.headers = {'token': config.token(), 'Accept': 'application/json'}
        profile = self.call('/api/user/auth/me')
        if not isinstance(profile, dict) or int(profile.get('id', 0)) != config.owner_id:
            raise LyricError('account_mismatch', '当前平台登录身份与配置的个人账号不一致')

    def call(self, path, method='GET', payload=None, content_type=None):
        headers = dict(self.headers)
        if content_type:
            headers['Content-Type'] = content_type
            body = payload
        elif payload is not None:
            headers['Content-Type'] = 'application/json; charset=utf-8'
            body = json.dumps(payload, ensure_ascii=False).encode('utf-8')
        else:
            body = None
        mutation = method != 'GET'
        raw = request(self.config.base_url + path, method, body, headers, self.config.timeout,
                      local=self.config.base_url.startswith(('http://127.0.0.1:', 'http://localhost:')), mutating=mutation)
        response = json_response(raw, mutating=mutation)
        if not isinstance(response, dict):
            raise LyricError('invalid_response', '平台返回结构无效', uncertain=mutation)
        if response.get('code') != 200:
            code = response.get('code')
            raise LyricError(f'business_{code}', f'平台拒绝了请求，业务码 {code}；未记录认证信息或正文',
                             retryable=code in (429, 503), uncertain=mutation and code not in (400, 403, 404, 409, 208))
        return response.get('data')

    def track(self, identity):
        value = self.call(f'/api/album/trackInfo/getTrackInfo/{identity}')
        if not isinstance(value, dict) or int(value.get('id', 0)) != identity:
            raise LyricError('invalid_track_response', '平台返回了无效的声音资料')
        return value

    def submissions(self, identity):
        value = self.call(f'/api/album/transcripts/tracks/{identity}/submissions')
        if not isinstance(value, dict) or not isinstance(value.get('records'), list):
            raise LyricError('invalid_submission_response', '平台提交列表结构无效')
        return value

    def preview(self, identity):
        value = self.call(f'/api/album/transcripts/revisions/{identity}')
        if not isinstance(value, dict) or not isinstance(value.get('cues'), list) or int(value.get('id', 0)) != identity:
            raise LyricError('invalid_preview_response', '平台版本预览结构无效')
        return value

    def submit(self, identity, text, source_name):
        boundary = 'bookworm-lyrics-' + uuid.uuid4().hex
        parts = []
        for name, value in (('sourceName', source_name), ('rightsConfirmed', 'true')):
            parts.append(f'--{boundary}\r\nContent-Disposition: form-data; name="{name}"\r\n\r\n{value}\r\n'.encode('utf-8'))
        parts.append(f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="transcript.lrc"\r\nContent-Type: text/plain; charset=utf-8\r\n\r\n'.encode('ascii'))
        parts.append(text.encode('utf-8'))
        parts.append(f'\r\n--{boundary}--\r\n'.encode('ascii'))
        return self.call(f'/api/album/transcripts/tracks/{identity}', 'POST', b''.join(parts),
                         f'multipart/form-data; boundary={boundary}')

    def approve(self, identity, reason):
        return self.call(f'/api/album/transcripts/revisions/{identity}/review', 'POST',
                         {'decision': 'approved', 'reason': reason})
