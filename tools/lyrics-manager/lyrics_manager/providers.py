import ipaddress
import json
import socket
import tomllib
import uuid
from pathlib import Path
from urllib.parse import urlsplit, urlunsplit

from .errors import LyricError
from .network import json_response, request


def metadata_only(track):
    if not isinstance(track, dict):
        raise LyricError('invalid_metadata', 'LRCLIB 元数据结构无效')
    fields = ('id', 'track_name', 'artist_name', 'album_name', 'duration_seconds',
              'instrumental', 'has_plain_lyrics', 'has_synced_lyrics', 'source_url')
    return {key: track.get(key) for key in fields}


class ManagedLrclibMetadata:
    def __init__(self, config):
        with config.agent_config.open('rb') as source:
            agent = tomllib.load(source)
        address = agent.get('mcp_servers', {}).get('magpie', {}).get('url', '')
        url = urlsplit(address)
        if url.hostname not in ('localhost', '127.0.0.1', '::1') or url.scheme not in ('http', 'https') or url.username or url.password:
            raise LyricError('hub_unavailable', '当前代理配置未提供可用的本机 Magpie Hub')
        self.address = address
        self.timeout = config.timeout
        self.tools = self.rpc('tools/list', {}).get('tools', [])

    def rpc(self, method, params):
        identity = str(uuid.uuid4())
        content = request(self.address, 'POST', json.dumps({'jsonrpc': '2.0', 'id': identity,
                          'method': method, 'params': params}).encode('utf-8'),
                          {'Content-Type': 'application/json', 'Accept': 'application/json, text/event-stream'},
                          timeout=self.timeout, local=True)
        text = content.decode('utf-8')
        try:
            envelopes = [json.loads(text)] if text.lstrip().startswith('{') else [json.loads(line[5:].strip()) for line in text.splitlines() if line.startswith('data:')]
            envelope = next(item for item in envelopes if item.get('id') == identity)
            if envelope.get('error'):
                raise ValueError('rpc')
            return envelope['result']
        except (ValueError, StopIteration, KeyError) as failure:
            raise LyricError('hub_response_invalid', 'Magpie 返回了无效 RPC 结果，未切换认证方式') from failure

    def call(self, suffix, arguments):
        matches = [tool for tool in self.tools if tool['name'].endswith('__' + suffix)
                   and 'LRCLIB' in tool.get('description', '').upper()]
        if len(matches) != 1:
            raise LyricError('tool_unavailable', '当前 LRCLIB 元数据工具缺失或存在歧义')
        response = self.rpc('tools/call', {'name': matches[0]['name'], 'arguments': arguments})
        if response.get('isError') or not response.get('structuredContent'):
            raise LyricError('metadata_unavailable', 'LRCLIB 元数据查询失败', retryable=True)
        return response['structuredContent']

    def search(self, title, artist, album=None):
        arguments = {'track_name': title, 'artist_name': artist, 'limit': 20}
        if album:
            arguments['album_name'] = album
        return [metadata_only(item) for item in self.call('search_tracks', arguments).get('results', [])]

    def track(self, identity):
        result = self.call('get_track', {'id': identity})
        if not result.get('track'):
            raise LyricError('metadata_missing', 'LRCLIB 未返回该记录')
        return metadata_only(result['track'])


class AuthorizedSourceLoader:
    def __init__(self, config):
        self.config = config

    def load(self, entry, input_root):
        source = self.config.source(entry.get('source_id', ''))
        provenance = {key: source.get(key) for key in ('id', 'kind', 'name', 'license', 'authorization_reference',
                                                     'storage_authorized', 'publication_authorized')}
        if source['kind'] == 'local':
            root = Path(input_root).resolve()
            filename = (root / entry.get('file', '')).resolve()
            if not filename.is_relative_to(root) or filename.suffix.lower() != '.lrc' or not filename.is_file():
                raise LyricError('invalid_file', '字幕文件须是输入目录中的 LRC 文件，不能越过输入目录')
            if filename.stat().st_size > 1024 * 1024:
                raise LyricError('file_too_large', '字幕文件不能超过 1 MB')
            content = filename.read_bytes()
            provenance['location'] = str(filename.relative_to(root))
        else:
            address = entry.get('url', '')
            url = urlsplit(address)
            allowed = source.get('allowed_hosts', [])
            if url.scheme != 'https' or not url.hostname or url.hostname not in allowed or url.username or url.password or url.fragment:
                raise LyricError('source_host_denied', '来源地址须为配置中精确允许的 HTTPS 主机，且不含登录凭据')
            try:
                addresses = socket.getaddrinfo(url.hostname, url.port or 443, type=socket.SOCK_STREAM)
                if not addresses or any(not ipaddress.ip_address(item[4][0]).is_global for item in addresses):
                    raise LyricError('private_source_denied', 'HTTPS 来源不能指向本机、私网或保留地址')
            except socket.gaierror as failure:
                raise LyricError('source_dns_failed', '歌词来源域名暂时无法解析', retryable=True) from failure
            content = request(address, timeout=self.config.timeout)
            provenance['location'] = urlunsplit((url.scheme, url.netloc, url.path, '', ''))
        if len(content) > 1024 * 1024:
            raise LyricError('file_too_large', '字幕文件不能超过 1 MB')
        try:
            return content.decode('utf-8-sig'), provenance
        except UnicodeDecodeError as failure:
            raise LyricError('invalid_encoding', '请使用 UTF-8 编码的 LRC 文件') from failure
