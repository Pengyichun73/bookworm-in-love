import argparse
import hashlib
import json
from pathlib import Path
import sys
import tomllib
import urllib.request
from urllib.parse import urlsplit

from seed import PRIVATE, ROOT, save


class ToolFailure(RuntimeError):
    def __init__(self, layer, message):
        super().__init__(message)
        self.layer = layer


def hub(method, params):
    configuration = tomllib.loads((Path.home() / '.codex/config.toml').read_text(encoding='utf-8'))
    url = configuration['mcp_servers']['magpie']['url']
    if urlsplit(url).hostname not in ['127.0.0.1', 'localhost', '::1']:
        raise RuntimeError('The configured loopback Magpie Hub is required')
    request = urllib.request.Request(url, json.dumps({'jsonrpc': '2.0', 'id': 1, 'method': method, 'params': params}).encode(),
        {'Content-Type': 'application/json', 'Accept': 'application/json, text/event-stream'})
    with urllib.request.build_opener(urllib.request.ProxyHandler({})).open(request, timeout=180) as response:
        text = response.read().decode()
    result = json.loads(next((line[6:] for line in text.splitlines() if line.startswith('data: ')), text))
    for _ in range(8):
        if result.get('error'):
            raise ToolFailure('jsonrpc', json.dumps(result['error'], ensure_ascii=False))
        if result.get('isError'):
            raise ToolFailure('tool', '\n'.join(item.get('text', '') for item in result.get('content', []) if item.get('type') == 'text'))
        if 'result' in result:
            result = result['result']
        elif 'content' in result:
            result = json.loads('\n'.join(item.get('text', '') for item in result['content'] if item.get('type') == 'text'))
        else:
            return result
    raise RuntimeError('Unexpected response envelope')


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--playlist', type=int, required=True)
    parser.add_argument('--apply', action='store_true')
    args = parser.parse_args()
    if args.playlist <= 0:
        raise RuntimeError('Playlist ID must be positive')
    directory = PRIVATE / f'playlist-{args.playlist}'
    directory.mkdir(parents=True, exist_ok=True)
    tools = {tool['name']: tool for tool in hub('tools/list', {})['tools']}
    for name in ['wangyiyun__status', 'wangyiyun__playlist', 'wangyiyun__download']:
        if name not in tools:
            raise RuntimeError(f'Managed tool not exposed: {name}')
    if not hub('tools/call', {'name': 'wangyiyun__status', 'arguments': {}}).get('logged_in'):
        raise RuntimeError('Sign in through the managed music plugin before downloading')
    filename = directory / 'downloads.json'
    if filename.exists():
        state = json.loads(filename.read_text(encoding='utf-8'))
    else:
        offset, songs = 0, []
        while True:
            page = hub('tools/call', {'name': 'wangyiyun__playlist', 'arguments': {'id': args.playlist, 'offset': offset, 'limit': 500}})
            save(directory / f'playlist-page-{offset}.json', page)
            songs.extend(page['songs'])
            if not page['more']:
                break
            if page['next_offset'] <= offset:
                raise RuntimeError('Playlist pagination did not advance')
            offset = page['next_offset']
        if len({song['id'] for song in songs}) != len(songs):
            raise RuntimeError('Playlist contains duplicate IDs; reconcile before import')
        state = {'playlistId': args.playlist, 'name': page['name'], 'songs': songs, 'records': {}}
        save(filename, state)
    print(json.dumps({'playlist': args.playlist, 'tracks': len(state['songs']), 'apply': args.apply}), flush=True)
    if not args.apply:
        return
    output = (ROOT / f'downloads/netease/playlists/{args.playlist}/audio').resolve()
    output.mkdir(parents=True, exist_ok=True)
    previous_path = ROOT / 'downloads/netease/manifests/download-liked-progress.json'
    previous = json.loads(previous_path.read_text(encoding='utf-8'))['songs'] if previous_path.exists() else {}
    for index, song in enumerate(state['songs'], 1):
        identity = str(song['id'])
        existing = state['records'].get(identity)
        if existing and existing.get('status') in ['downloaded', 'reused']:
            if Path(existing['path']).is_file():
                continue
            raise RuntimeError('A confirmed local download disappeared')
        if existing and existing.get('status') == 'unavailable':
            continue
        try:
            prior = previous.get(identity)
            first = directory / 'first-download.json'
            if prior and prior.get('state') == 'downloaded' and Path(prior['path']).is_file():
                result = prior.copy()
                reused = True
            elif index == 1 and first.exists() and Path(json.loads(first.read_text(encoding='utf-8'))['path']).is_file():
                result = json.loads(first.read_text(encoding='utf-8'))
                reused = False
            else:
                result = hub('tools/call', {'name': 'wangyiyun__download', 'arguments': {
                    'id': song['id'], 'output_dir': str(output), 'quality': 'exhigh', 'playback_fallback': False}})
                reused = False
            path = Path(result['path']).resolve()
            if not path.is_relative_to((ROOT / 'downloads').resolve()) or not path.is_file():
                raise RuntimeError('Download returned an unexpected local path')
            if result.get('needs_ncm_conversion') or path.suffix.lower() not in ['.mp3', '.flac', '.m4a']:
                state['records'][identity] = {'status': 'unavailable', 'reason': 'requires-unavailable-decoder', 'path': str(path)}
            else:
                with path.open('rb') as stream:
                    digest = hashlib.file_digest(stream, 'sha256').hexdigest()
                state['records'][identity] = {**song, **result, 'path': str(path), 'sha256': digest, 'status': 'reused' if reused else 'downloaded'}
        except ToolFailure as failure:
            save(directory / f'download-error-{identity}.json', {'layer': failure.layer, 'message': str(failure)})
            if failure.layer != 'tool' or any(term in str(failure).lower() for term in ['登录', 'cookie', 'eof', 'timed out', 'timeout']):
                raise RuntimeError('Download stopped for a connection or session problem; no account switch') from None
            state['records'][identity] = {'status': 'unavailable', 'reason': 'provider-download-rejected'}
        save(filename, state)
        print(json.dumps({'phase': 'download', 'completed': index, 'total': len(state['songs']), 'songId': song['id'], 'status': state['records'][identity]['status']}), flush=True)
    print(json.dumps({'downloaded': sum(row['status'] == 'downloaded' for row in state['records'].values()),
                      'reused': sum(row['status'] == 'reused' for row in state['records'].values()),
                      'unavailable': sum(row['status'] == 'unavailable' for row in state['records'].values())}), flush=True)


if __name__ == '__main__':
    sys.stdout.reconfigure(encoding='utf-8')
    main()
