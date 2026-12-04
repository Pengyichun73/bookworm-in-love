import bisect
import hashlib
import json
import re
from dataclasses import dataclass

from .errors import LyricError


TIMESTAMP = re.compile(r'\[(\d{1,3}):(\d{2})(?:[.,](\d{1,3}))?\]')
TAG = re.compile(r'^\[([A-Za-z]+):([^\]]*)\]\s*$')


@dataclass(frozen=True)
class ParsedLrc:
    metadata: dict
    cues: list
    normalized_lrc: str
    content_hash: str


def milliseconds(value):
    match = re.fullmatch(r'(\d{1,3}):(\d{2})(?:[.,](\d{1,3}))?', value.strip())
    if not match or int(match[2]) >= 60:
        raise LyricError('invalid_time', 'LRC 时间字段无效')
    return int(match[1]) * 60000 + int(match[2]) * 1000 + int(((match[3] or '') + '000')[:3])


def read_metadata(raw):
    result = {}
    for line in raw.replace('\ufeff', '').splitlines():
        match = TAG.fullmatch(line.strip())
        if match:
            key, value = match[1].lower(), match[2].strip()
            if key in ('ti', 'ar', 'al', 'length', 'offset') and key in result and result[key] != value:
                raise LyricError('conflicting_metadata', f'LRC 中存在冲突的 {key} 标签')
            result[key] = value
    if 'length' in result:
        result['duration_ms'] = milliseconds(result['length'])
    return result


def parse(raw, duration_ms):
    if not raw or len(raw) > 500000 or '\0' in raw or duration_ms <= 0:
        raise LyricError('invalid_lrc', '字幕为空、过大或音频时长无效')
    text = raw.replace('\ufeff', '').replace('\r\n', '\n').replace('\r', '\n')
    metadata = read_metadata(text)
    try:
        offset = int(metadata.get('offset', '0'))
    except ValueError as failure:
        raise LyricError('invalid_offset', 'LRC offset 必须为整数毫秒') from failure
    timed = []
    for line in text.splitlines():
        if not line.strip() or TAG.fullmatch(line.strip()):
            continue
        matches = list(TIMESTAMP.finditer(line))
        if not matches or line[:matches[0].start()].strip():
            raise LyricError('untimed_text', 'LRC 含无时间戳正文或不支持的时间格式，请修正后再导入')
        if any(line[previous.end():following.start()].strip() for previous, following in zip(matches, matches[1:])):
            raise LyricError('invalid_timing', '逐字歌词须先转换为逐句 LRC')
        words = re.sub(r'<[^>]*>', '', line[matches[-1].end():]).strip()
        words = ''.join(character for character in words if ord(character) >= 32 or character == '\t')
        if not words:
            continue
        if len(words) > 1000:
            raise LyricError('line_too_long', '单句不能超过 1000 字')
        for match in matches:
            start = milliseconds(match[0][1:-1]) + offset
            if start < 0 or start >= duration_ms:
                raise LyricError('outside_audio', 'LRC 时间戳超出实际音频范围，未截断或编造时间轴')
            timed.append((start, words))
            if len(timed) > 5000:
                raise LyricError('too_many_cues', '字幕不能超过 5000 个片段')
    if not timed:
        raise LyricError('empty_cues', '没有可导入的逐句字幕')
    timed.sort(key=lambda item: item[0])
    starts = sorted({start for start, _ in timed})
    cues = []
    for start, words in timed:
        following = bisect.bisect_right(starts, start)
        end = starts[following] if following < len(starts) else duration_ms
        cues.append({'startMs': start, 'endMs': end, 'text': words})
    normalized = '\n'.join(f'[{start // 60000:02d}:{start // 1000 % 60:02d}.{start % 1000:03d}]{words}' for start, words in timed) + '\n'
    encoded = json.dumps(cues, ensure_ascii=False, separators=(',', ':'))
    return ParsedLrc(metadata, cues, normalized, hashlib.sha256(encoded.encode('utf-8')).hexdigest())
