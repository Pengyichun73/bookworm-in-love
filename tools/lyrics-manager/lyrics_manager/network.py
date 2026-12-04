import json
import socket
import urllib.error
import urllib.request

from .errors import LyricError


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, request, response, code, message, headers, new_url):
        return None


def request(url, method='GET', body=None, headers=None, timeout=30, local=False, mutating=False):
    handlers = [NoRedirect()]
    if local:
        handlers.append(urllib.request.ProxyHandler({}))
    opener = urllib.request.build_opener(*handlers)
    call = urllib.request.Request(url, data=body, method=method, headers=headers or {})
    try:
        with opener.open(call, timeout=timeout) as response:
            content = response.read(2 * 1024 * 1024 + 1)
            if len(content) > 2 * 1024 * 1024:
                raise LyricError('response_too_large', '接口响应超过模块处理上限', uncertain=mutating)
            return content
    except urllib.error.HTTPError as failure:
        raise LyricError(f'http_{failure.code}', f'接口返回 HTTP {failure.code}，未记录敏感响应正文',
                         retryable=failure.code == 429 or failure.code >= 500,
                         uncertain=mutating and failure.code >= 500) from failure
    except (urllib.error.URLError, TimeoutError, socket.timeout, ConnectionError, OSError) as failure:
        raise LyricError('transport_failure', '网络连接未完成；写请求结果须核对后再重试',
                         retryable=not mutating, uncertain=mutating) from failure


def json_response(content, mutating=False):
    try:
        return json.loads(content.decode('utf-8'))
    except (UnicodeDecodeError, json.JSONDecodeError) as failure:
        raise LyricError('invalid_response', '接口未返回有效 JSON', uncertain=mutating) from failure
