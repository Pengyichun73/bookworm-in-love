import argparse
import json
import sqlite3
import sys
import tempfile
from decimal import Decimal
from pathlib import Path

from .config import Config
from .errors import LyricError
from .matching import artists, match
from .platform import PlatformClient
from .providers import ManagedLrclibMetadata
from .storage import Store, workspace_lock
from .workflow import Workflow, catalog_from_import, load_catalog


def output(value):
    print(json.dumps(value, ensure_ascii=False, indent=2))


def private_write(config, filename, value):
    target = (config.workspace / filename).resolve()
    if not target.is_relative_to(config.workspace) or target == config.workspace:
        raise LyricError('output_outside_workspace', '输出必须位于配置的本机私有工作区')
    target.parent.mkdir(parents=True, exist_ok=True, mode=0o700)
    with tempfile.NamedTemporaryFile(mode='w', encoding='utf-8', prefix='.lyrics-', suffix='.tmp', dir=target.parent, delete=False) as stream:
        temporary = Path(stream.name)
        stream.write(json.dumps(value, ensure_ascii=False, indent=2) + '\n')
    temporary.replace(target)
    return str(target)


def parser():
    result = argparse.ArgumentParser(description='个人歌词管理框架：默认本地解析，上传和发布分别显式执行')
    result.add_argument('--config', default='config.toml', help='本机 TOML 配置路径；不在参数中传递 Token')
    commands = result.add_subparsers(dest='command', required=True)
    metadata = commands.add_parser('metadata', help='仅查询 LRCLIB 元数据，不获取歌词正文')
    metadata_commands = metadata.add_subparsers(dest='metadata_command', required=True)
    search = metadata_commands.add_parser('search')
    search.add_argument('--title', required=True)
    search.add_argument('--artist', required=True)
    search.add_argument('--album')
    get = metadata_commands.add_parser('get')
    get.add_argument('id', type=int)
    catalog = commands.add_parser('catalog-from-import', help='从已确认的本机音频导入清单建立目录')
    catalog.add_argument('--selected', required=True)
    catalog.add_argument('--platform-manifest', required=True)
    catalog.add_argument('--output', default='catalog.json')
    refresh = commands.add_parser('catalog-refresh', help='以当前个人账号刷新目录中的媒体标识及实际时长')
    refresh.add_argument('--catalog', required=True)
    refresh.add_argument('--output', default='catalog-current.json')
    matching = commands.add_parser('match', help='对已取得的元数据做确定性版本匹配')
    matching.add_argument('--metadata', required=True)
    matching.add_argument('--catalog', required=True)
    prepare = commands.add_parser('prepare', help='批量读取、校验和解析 LRC，仅写本机任务库')
    inputs = prepare.add_mutually_exclusive_group(required=True)
    inputs.add_argument('--manifest')
    inputs.add_argument('--directory')
    prepare.add_argument('--catalog', required=True)
    prepare.add_argument('--source', help='目录批量导入时默认使用的来源 ID')
    listing = commands.add_parser('list')
    listing.add_argument('--state')
    inspect = commands.add_parser('inspect')
    inspect.add_argument('id')
    inspect.add_argument('--include-cues', action='store_true', help='显式显示本机已导入的字幕片段')
    export = commands.add_parser('export', help='导出本机解析结果和来源信息，不对外发布')
    export.add_argument('id')
    export.add_argument('--output', required=True)
    submit = commands.add_parser('submit', help='提交到已有字幕审核接口，平台内容管理员也可预览')
    submit_group = submit.add_mutually_exclusive_group(required=True)
    submit_group.add_argument('--id')
    submit_group.add_argument('--all-ready', action='store_true')
    submit.add_argument('--share-with-reviewers', action='store_true')
    reconcile = commands.add_parser('reconcile', help='核对结果不确定的远端提交，不盲目重传')
    reconcile.add_argument('id')
    retry = commands.add_parser('retry', help='仅将确定失败且允许重试的上传任务恢复 ready')
    retry.add_argument('id')
    approve = commands.add_parser('approve', help='调用现有审批发布接口；默认禁用')
    approve.add_argument('id')
    approve.add_argument('--publish', action='store_true')
    approve.add_argument('--reason', required=True)
    logs = commands.add_parser('logs')
    logs.add_argument('--id')
    return result


def run(args, config, store):
    workflow = Workflow(config, store)
    if args.command == 'catalog-from-import':
        data = catalog_from_import(args.selected, args.platform_manifest)
        return {'tracks': len(data['tracks']), 'file': private_write(config, args.output, data), 'platform_refreshed': False}
    if args.command == 'catalog-refresh':
        client = PlatformClient(config)
        tracks = load_catalog(args.catalog)
        refreshed = []
        for target in tracks:
            current = client.track(int(target['track_id']))
            media = current.get('mediaFileId')
            duration = int(Decimal(str(current.get('mediaDuration') or 0)) * 1000)
            if not media or duration <= 0:
                raise LyricError('media_not_ready', '曲目媒体尚未就绪，目录未部分覆盖')
            refreshed.append({**target, 'media_file_id': str(media), 'duration_ms': duration,
                              'album_id': int(current['albumId']), 'platform_title': current.get('trackTitle')})
        return {'tracks': len(refreshed), 'file': private_write(config, args.output, {'tracks': refreshed}), 'platform_refreshed': True}
    if args.command == 'match':
        source = json.loads(Path(args.metadata).read_text(encoding='utf-8-sig'))
        if 'track_name' in source:
            source = {'title': source['track_name'], 'artists': artists(source.get('artist_name')),
                      'album': source.get('album_name'), 'duration_ms': round(float(source.get('duration_seconds') or 0) * 1000)}
        target, reasons, candidates = match(source, load_catalog(args.catalog), config.tolerance_ms)
        return {'matched_track_id': target['track_id'] if target and not reasons else None, 'reasons': reasons,
                'candidates': [{'track_id': item['target']['track_id'], 'reasons': item['reasons']} for item in candidates]}
    if args.command == 'prepare':
        if args.manifest:
            manifest = Path(args.manifest).resolve()
            entries = json.loads(manifest.read_text(encoding='utf-8-sig')).get('items', [])
            root = manifest.parent
        else:
            root = Path(args.directory).resolve()
            if not root.is_dir() or not args.source:
                raise LyricError('input_required', '目录导入须指定有效目录及 --source')
            entries = []
            for filename in sorted(root.rglob('*')):
                if filename.is_file() and filename.suffix.lower() == '.lrc':
                    if not filename.resolve().is_relative_to(root):
                        raise LyricError('input_outside_directory', '输入目录含指向目录外部的 LRC 链接')
                    sidecar = filename.with_suffix(filename.suffix + '.json')
                    if sidecar.is_file() and (not sidecar.resolve().is_relative_to(root) or sidecar.stat().st_size > 1024 * 1024):
                        raise LyricError('invalid_sidecar', '伴随元数据须位于输入目录内，且不超过 1 MB')
                    fields = json.loads(sidecar.read_text(encoding='utf-8-sig')) if sidecar.is_file() else {}
                    entries.append({**fields, 'file': str(filename.relative_to(root)), 'source_id': fields.get('source_id', args.source)})
        if not isinstance(entries, list) or not entries or len(entries) > 1000:
            raise LyricError('invalid_batch', '每批须有 1 至 1000 个导入条目')
        return workflow.prepare(entries, root, load_catalog(args.catalog))
    if args.command == 'list':
        return store.items(args.state)
    if args.command in ('inspect', 'export'):
        item = store.get(args.id)
        if args.command == 'export':
            return {'file': private_write(config, args.output, item), 'private_only': True}
        payload = item['payload']
        safe = {key: value for key, value in item.items() if key != 'payload'}
        safe.update({'metadata': payload.get('metadata'), 'reasons': payload.get('reasons'), 'candidates': payload.get('candidates'),
                     'content_hash': payload.get('content_hash'), 'source_id': payload['source']['id'],
                     'cue_count': len(payload.get('cues', []))})
        if args.include_cues:
            safe['cues'] = payload.get('cues', [])
        return safe
    if args.command == 'submit':
        identities = [args.id] if args.id else [item['id'] for item in store.items('ready')]
        results = []
        for identity in identities:
            try:
                results.append(workflow.submit(identity, args.share_with_reviewers))
            except LyricError as failure:
                store.event(identity, 'submit_command_failed', {'code': failure.code})
                results.append({'id': identity, 'error_code': failure.code, 'message': str(failure)})
                if failure.code in ('account_mismatch', 'token_missing', 'business_208', 'http_401', 'http_403', 'private_default'):
                    break
        return results
    if args.command == 'reconcile':
        return workflow.reconcile(args.id)
    if args.command == 'approve':
        return workflow.approve(args.id, args.publish, args.reason)
    if args.command == 'retry':
        item = store.get(args.id)
        if item['state'] != 'failed' or not item['retryable']:
            raise LyricError('retry_denied', '只重试已确定失败且标记为可重试的上传；未知结果须先 reconcile')
        store.transition(args.id, ['failed'], 'ready')
        return {'id': args.id, 'state': 'ready'}
    if args.command == 'logs':
        return store.events(args.id)
    raise LyricError('unknown_command', '不支持的命令')


def main():
    if hasattr(sys.stdout, 'reconfigure'):
        sys.stdout.reconfigure(encoding='utf-8')
        sys.stderr.reconfigure(encoding='utf-8')
    try:
        args = parser().parse_args()
        config = Config.load(args.config)
        if args.command == 'metadata':
            client = ManagedLrclibMetadata(config)
            value = client.track(args.id) if args.metadata_command == 'get' else client.search(args.title, args.artist, args.album)
            output(value)
            return 0
        config.require_owner()
        with workspace_lock(config.workspace):
            store = Store(config)
            try:
                value = run(args, config, store)
                output(value)
                return 1 if isinstance(value, list) and any(item.get('error_code') or item.get('state') == 'failed' for item in value) else 0
            finally:
                store.close()
    except LyricError as failure:
        output({'error_code': failure.code, 'message': str(failure), 'retryable': failure.retryable, 'uncertain': failure.uncertain})
        return 1
    except (OSError, ValueError, KeyError, TypeError, sqlite3.Error) as failure:
        output({'error_code': 'invalid_configuration_or_input', 'error_type': type(failure).__name__,
                'message': '配置或输入无效，未输出凭据、歌词正文或敏感回包'})
        return 1
