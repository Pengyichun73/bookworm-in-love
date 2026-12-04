import hashlib
import json
from decimal import Decimal
from pathlib import Path

from .errors import LyricError
from .lrc import parse, read_metadata
from .matching import artists, match, normalized
from .platform import PlatformClient
from .providers import AuthorizedSourceLoader, ManagedLrclibMetadata


def load_catalog(filename):
    value = json.loads(Path(filename).read_text(encoding='utf-8-sig'))
    tracks = value.get('tracks', [])
    ids = [int(item['track_id']) for item in tracks]
    if not tracks or any(identity <= 0 for identity in ids) or len(ids) != len(set(ids)):
        raise LyricError('invalid_catalog', '曲目目录为空、编号无效或重复')
    return tracks


def catalog_from_import(selected_file, platform_file):
    selected = json.loads(Path(selected_file).read_text(encoding='utf-8-sig'))
    platform = json.loads(Path(platform_file).read_text(encoding='utf-8-sig'))
    result = []
    for song in selected.get('songs', []):
        imported = platform.get('songs', {}).get(str(song['id']))
        if not imported or not imported.get('confirmed') or not imported.get('trackId'):
            continue
        result.append({'track_id': int(imported['trackId']), 'title': song['name'], 'artists': song['artists'],
                       'album': song.get('album', ''), 'duration_ms': int(Decimal(str(song.get('actualDurationSeconds', 0))) * 1000),
                       'media_file_id': str(imported.get('mediaFileId', '')), 'album_id': platform.get('albumId'),
                       'provenance': 'existing-local-audio-import-manifest'})
    if not result:
        raise LyricError('empty_catalog', '导入清单中没有已确认的曲目映射')
    return {'tracks': result}


class Workflow:
    def __init__(self, config, store):
        self.config = config
        self.store = store

    def prepare(self, entries, input_root, catalog):
        results = []
        loader = AuthorizedSourceLoader(self.config)
        metadata_client = None
        for number, entry in enumerate(entries, 1):
            try:
                raw, provenance = loader.load(entry, input_root)
                tags = read_metadata(raw)
                supplied = entry.get('metadata', {})
                source = {'title': supplied.get('title') or tags.get('ti'),
                          'artists': artists(supplied.get('artists') or tags.get('ar')),
                          'album': supplied.get('album') or tags.get('al'),
                          'duration_ms': supplied.get('duration_ms') or tags.get('duration_ms')}
                conflicts = []
                if supplied.get('duration_seconds') is not None:
                    duration_ms = round(float(supplied['duration_seconds']) * 1000)
                    if source.get('duration_ms') and abs(int(source['duration_ms']) - duration_ms) > self.config.tolerance_ms:
                        conflicts.append('source_duration_conflict')
                    source['duration_ms'] = duration_ms
                tag_source = {'title': tags.get('ti'), 'artists': artists(tags.get('ar')), 'album': tags.get('al'), 'duration_ms': tags.get('duration_ms')}
                for key in ('title', 'album'):
                    if tag_source[key] and supplied.get(key) and normalized(tag_source[key]) != normalized(supplied[key]):
                        conflicts.append(f'source_{key}_conflict')
                if tag_source['artists'] and supplied.get('artists') and {normalized(item) for item in tag_source['artists']} != {normalized(item) for item in artists(supplied['artists'])}:
                    conflicts.append('source_artists_conflict')
                if tags.get('duration_ms') and source.get('duration_ms') and abs(int(tags['duration_ms']) - int(source['duration_ms'])) > self.config.tolerance_ms:
                    conflicts.append('source_duration_conflict')
                if entry.get('lrclib_id'):
                    metadata_client = metadata_client or ManagedLrclibMetadata(self.config)
                    record = metadata_client.track(int(entry['lrclib_id']))
                    queried = {'title': record['track_name'], 'artists': artists(record['artist_name']), 'album': record['album_name'],
                               'duration_ms': round(float(record['duration_seconds'] or 0) * 1000)}
                    for key in ('title', 'album'):
                        if source.get(key) and normalized(source[key]) != normalized(queried[key]):
                            conflicts.append(f'lrclib_{key}_conflict')
                    if source['artists'] and {normalized(item) for item in source['artists']} != {normalized(item) for item in queried['artists']}:
                        conflicts.append('lrclib_artists_conflict')
                    if source.get('duration_ms') and abs(int(source['duration_ms']) - queried['duration_ms']) > self.config.tolerance_ms:
                        conflicts.append('lrclib_duration_conflict')
                    source = {key: source.get(key) or value for key, value in queried.items()}
                    provenance['lrclib_metadata'] = record
                target, reasons, evaluated = match(source, catalog, self.config.tolerance_ms, entry.get('track_id'))
                reasons = sorted(set(reasons + conflicts))
                payload = {'source': provenance, 'metadata': source, 'target': target, 'reasons': reasons,
                           'candidates': [{'track_id': item['target']['track_id'], 'reasons': item['reasons']} for item in evaluated],
                           'raw_lrc': raw, 'content_hash': hashlib.sha256(raw.encode('utf-8')).hexdigest()}
                if target:
                    parsed = parse(raw, int(target['duration_ms']))
                    payload.update({'cues': parsed.cues, 'normalized_lrc': parsed.normalized_lrc, 'content_hash': parsed.content_hash})
                state = 'needs_review' if reasons or target is None else 'ready'
                identity, duplicate = self.store.put(payload, state)
                stored = self.store.get(identity)
                results.append({'row': number, 'id': identity, 'track_id': stored['track_id'], 'state': stored['state'],
                                'duplicate': duplicate, 'reasons': reasons})
            except (LyricError, ValueError, KeyError, TypeError, OSError) as failure:
                code = failure.code if isinstance(failure, LyricError) else 'invalid_input'
                self.store.event(None, 'prepare_failed', {'row': number, 'code': code})
                results.append({'row': number, 'state': 'failed', 'error_code': code,
                                'message': str(failure) if isinstance(failure, LyricError) else '请检查该行的文件、元数据和字段格式'})
        return results

    def source_policy(self, item):
        snapshot = item['payload']['source']
        current = self.config.source(snapshot['id'])
        for key in ('license', 'authorization_reference', 'kind'):
            if snapshot.get(key) != current.get(key):
                raise LyricError('source_policy_changed', '来源许可记录已变化，请重新准备任务并保留新的授权依据')
        return current

    def ensure_target(self, client, item):
        target = item['payload']['target']
        track = client.track(item['track_id'])
        expected_media = target.get('media_file_id')
        if not expected_media or str(track.get('mediaFileId')) != str(expected_media):
            raise LyricError('media_changed', '缺少可信媒体标识或音频已更换，请刷新曲目目录后重新匹配')
        if target.get('album_id') is not None and int(track.get('albumId', 0)) != int(target['album_id']):
            raise LyricError('album_changed', '曲目已移动到其他专辑，请重新匹配')
        if target.get('platform_title') and track.get('trackTitle') != target['platform_title']:
            raise LyricError('title_changed', '平台声音标题已变化，请重新匹配')
        actual_duration = int(Decimal(str(track.get('mediaDuration') or 0)) * 1000)
        if actual_duration != int(target['duration_ms']):
            raise LyricError('duration_changed', '平台音频时长已变化，请重新解析时间轴')
        if track.get('status') != '0501':
            raise LyricError('track_not_published', '现有字幕接口要求声音已审核发布')
        parsed = parse(item['payload']['normalized_lrc'], actual_duration)
        if parsed.cues != item['payload']['cues']:
            raise LyricError('payload_changed', '任务字幕与规范化 LRC 不一致，拒绝上传')
        return track

    def remote_match(self, client, item):
        expected_source = self.source_name(item)
        records = client.submissions(item['track_id']).get('records', [])
        matches = []
        for record in records:
            if record.get('source_name') != expected_source:
                continue
            preview = client.preview(int(record['id']))
            if preview.get('cues') == item['payload'].get('cues'):
                matches.append(record)
        if len(matches) > 1:
            raise LyricError('remote_ambiguous', '平台存在多个相同来源版本，请人工核对版本编号')
        return matches[0] if matches else None

    def source_name(self, item):
        return f"{str(item['payload']['source'].get('name') or '个人字幕')[:100]} · lm:{item['id'][:24]}"

    def submit(self, identity, share_with_reviewers):
        if not share_with_reviewers:
            raise LyricError('private_default', '默认仅本地保存。现有平台允许提交者和内容管理员预览，提交须显式使用 --share-with-reviewers')
        item = self.store.get(identity)
        if item['state'] in ('submitted', 'approved'):
            return {'id': identity, 'state': item['state'], 'revision_id': item['revision_id'], 'reused': True}
        if item['state'] != 'ready':
            raise LyricError('not_ready', '只有匹配和解析完成的 ready 任务可以上传；未知结果须先 reconcile')
        self.source_policy(item)
        client = PlatformClient(self.config)
        self.ensure_target(client, item)
        existing = self.remote_match(client, item)
        if existing:
            if existing['status'] != 'pending':
                raise LyricError('remote_finalized', '该来源版本已有终态，默认不重新发布或恢复历史版本')
            self.store.transition(identity, ['ready'], 'submitted', revision_id=int(existing['id']))
            return {'id': identity, 'state': 'submitted', 'revision_id': existing['id'], 'reused': True}
        self.store.transition(identity, ['ready'], 'submitting', attempt=True)
        try:
            revision = client.submit(item['track_id'], item['payload']['normalized_lrc'], self.source_name(item))
            if not isinstance(revision, int) or revision <= 0:
                raise LyricError('invalid_revision', '上传未返回有效字幕版本编号', uncertain=True)
            self.store.transition(identity, ['submitting'], 'submitted', revision_id=revision)
            return {'id': identity, 'state': 'submitted', 'revision_id': revision}
        except LyricError as failure:
            self.store.transition(identity, ['submitting'], 'submission_unknown' if failure.uncertain else 'failed', error=failure)
            raise

    def reconcile(self, identity):
        item = self.store.get(identity)
        if item['state'] not in ('submission_unknown', 'approval_unknown', 'submitted'):
            raise LyricError('not_reconcilable', '该状态无需核对远端提交结果')
        client = PlatformClient(self.config)
        self.ensure_target(client, item)
        if item['revision_id']:
            preview = client.preview(item['revision_id'])
            if int(preview.get('trackId', 0)) != item['track_id'] or preview.get('cues') != item['payload']['cues']:
                raise LyricError('revision_mismatch', '远端版本所属声音或正文与本地记录不一致')
            record = {'id': preview['id'], 'status': preview.get('status')}
        else:
            record = self.remote_match(client, item)
        if record is None:
            self.store.event(identity, 'reconcile_unresolved', {'reason': 'not_found_in_recent_30_versions'})
            return {'id': identity, 'state': item['state'], 'resolved': False,
                    'message': '最近30个可见版本中未找到匹配，不能证明写入未发生，未自动重传'}
        if item['revision_id'] and int(record['id']) != item['revision_id']:
            raise LyricError('revision_mismatch', '远端版本编号与已记录的提交结果不一致')
        if record['status'] not in ('pending', 'approved'):
            return {'id': identity, 'state': item['state'], 'resolved': False, 'remote_status': record['status']}
        state = 'approved' if record['status'] == 'approved' else 'submitted'
        self.store.transition(identity, [item['state']], state, revision_id=int(record['id']))
        return {'id': identity, 'state': state, 'revision_id': int(record['id']), 'resolved': True}

    def approve(self, identity, publish, reason):
        if not publish or not self.config.allow_publish:
            raise LyricError('publication_disabled', '审批通过会调用现有发布接口；默认禁用，须同时配置 allow_publish=true 并使用 --publish')
        if not reason or not reason.strip() or len(reason) > 500:
            raise LyricError('review_reason_required', '请填写 1 至 500 字的真实审核说明')
        item = self.store.get(identity)
        policy = self.source_policy(item)
        if policy.get('publication_authorized') is not True:
            raise LyricError('publication_not_authorized', '该来源未声明允许在平台发布，不能调用共享发布接口')
        if item['state'] == 'approved':
            return {'id': identity, 'state': 'approved', 'revision_id': item['revision_id'], 'reused': True}
        if item['state'] != 'submitted':
            raise LyricError('not_submitted', '审批前必须有确定的已提交版本；未知结果须先核对')
        client = PlatformClient(self.config)
        self.ensure_target(client, item)
        preview = client.preview(item['revision_id'])
        if preview.get('cues') != item['payload']['cues']:
            raise LyricError('revision_changed', '平台版本正文与本地解析结果不一致')
        if preview.get('status') == 'approved':
            self.store.transition(identity, ['submitted'], 'approved')
            return {'id': identity, 'state': 'approved', 'revision_id': item['revision_id'], 'reused': True}
        if preview.get('status') != 'pending':
            raise LyricError('remote_finalized', '只审批待审核版本，不恢复已驳回、撤回或被替代的版本')
        self.store.event(identity, 'publication_authorization', {
            'source_id': policy['id'], 'license': policy['license'],
            'authorization_reference': policy['authorization_reference'], 'publication_authorized': True})
        self.store.transition(identity, ['submitted'], 'approving', attempt=True)
        try:
            client.approve(item['revision_id'], reason.strip())
            self.store.transition(identity, ['approving'], 'approved')
        except LyricError as failure:
            self.store.transition(identity, ['approving'], 'approval_unknown' if failure.uncertain else 'submitted', error=failure)
            raise
        return {'id': identity, 'state': 'approved', 'revision_id': item['revision_id']}
