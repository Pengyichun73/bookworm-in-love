import re
import unicodedata


def normalized(value):
    text = unicodedata.normalize('NFKC', str(value or '')).casefold()
    return ''.join(character for character in text if not unicodedata.category(character).startswith(('P', 'Z', 'S')))


def artists(value):
    if isinstance(value, list):
        return [str(item).strip() for item in value if str(item).strip()]
    return [part.strip() for part in re.split(r'\s*(?:/|;|；)\s*', str(value or '')) if part.strip()]


def validate(source, target, tolerance_ms):
    reasons = []
    for key in ('title', 'album'):
        if not source.get(key) or not target.get(key):
            reasons.append(f'{key}_missing')
        elif normalized(source[key]) != normalized(target[key]):
            reasons.append(f'{key}_mismatch')
    source_artists = {normalized(item) for item in artists(source.get('artists'))}
    target_artists = {normalized(item) for item in artists(target.get('artists'))}
    if not source_artists or not target_artists:
        reasons.append('artists_missing')
    elif source_artists != target_artists:
        reasons.append('artists_mismatch')
    source_duration = source.get('duration_ms')
    target_duration = target.get('duration_ms')
    if not source_duration or not target_duration:
        reasons.append('duration_missing')
    elif abs(int(source_duration) - int(target_duration)) > tolerance_ms:
        reasons.append('duration_mismatch')
    return reasons


def match(source, catalog, tolerance_ms, track_id=None):
    if track_id is not None:
        candidates = [item for item in catalog if int(item['track_id']) == int(track_id)]
    else:
        candidates = [item for item in catalog if normalized(item.get('title')) == normalized(source.get('title'))]
    evaluated = [{'target': item, 'reasons': validate(source, item, tolerance_ms)} for item in candidates]
    eligible = [item['target'] for item in evaluated if not item['reasons']]
    if len(eligible) == 1:
        return eligible[0], [], evaluated
    if len(eligible) > 1:
        return None, ['ambiguous_version'], evaluated
    reasons = sorted({reason for item in evaluated for reason in item['reasons']}) or ['no_match']
    return candidates[0] if len(candidates) == 1 else None, reasons, evaluated
