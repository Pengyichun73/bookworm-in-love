import math
import re


BOOLEAN_FEATURES = {
    'ai.ingestion.enabled', 'ai.ingestion.events-enabled', 'ai.ingestion.local-batch-enabled',
    'ai.embedding.local-only', 'ai.knowledge.bm25.enabled', 'ai.knowledge.bm25.projection-enabled',
    'ai.knowledge.diversity.enabled', 'ai.knowledge.window-expansion.enabled',
    'ai.knowledge.chunking.enabled', 'ai.runtime.retrieval-dag-enabled',
    'ai.runtime.public-reads.singleflight-enabled', 'ai.runtime.remote-rerank.adaptive-enabled',
    'ai.ingestion.fair-scheduling-enabled', 'ai.ingestion.retry.enabled',
}
INTEGER_FEATURES = {
    'ai.chat.stream-timeout-seconds': (8, 90),
    'ai.runtime.retrieval-dag-queue-capacity': (1, 32),
    'ai.runtime.public-reads.max-keys': (1, 32),
    'ai.runtime.public-reads.max-subscribers': (1, 128),
    'ai.runtime.public-reads.wait-timeout-ms': (100, 15000),
    'ai.runtime.remote-rerank.min-concurrency': (1, 2),
    'ai.runtime.remote-rerank.max-concurrency': (1, 2),
    'ai.runtime.remote-rerank.min-samples': (10, 1000),
    'ai.runtime.remote-rerank.target-latency-ms': (100, 30000),
    'ai.runtime.remote-rerank.cooldown-ms': (1000, 60000),
    'ai.runtime.remote-rerank.sample-window-seconds': (5, 300),
    'ai.knowledge.bm25.timeout-seconds': (1, 10),
    'ai.knowledge.bm25.batch-size': (1, 100),
    'ai.knowledge.diversity.max-per-source': (1, 20),
    'ai.knowledge.window-expansion.max-tokens': (512, 32768),
    'ai.knowledge.window-expansion.neighbors-per-side': (1, 3),
    'ai.knowledge.window-expansion.max-token-checks': (2, 32),
    'ai.knowledge.chunking.max-tokens': (128, 480),
    'ai.knowledge.chunking.overlap-tokens': (0, 64),
    'ai.knowledge.rrf.rank-constant': (1, 200),
    'ai.ingestion.retry.base-delay-seconds': (1, 60),
    'ai.ingestion.retry.max-delay-seconds': (60, 3600),
    'ai.ingestion.retry.max-attempt-seconds': (30, 3600),
    'ai.ingestion.batch-size': (1, 500), 'ai.ingestion.pages-per-run': (1, 100),
    'ai.ingestion.jobs-per-run': (1, 20), 'ai.ingestion.max-attempts': (1, 10),
    'ai.ingestion.lease-seconds': (60, 3600),
}
DECIMAL_FEATURES = {
    'ai.knowledge.diversity.relevance-weight': (0.5, 1.0),
    'ai.knowledge.rrf.vector-weight': (0.0, 4.0),
    'ai.knowledge.rrf.bm25-weight': (0.0, 4.0),
    'ai.knowledge.rrf.keyword-weight': (0.0, 4.0),
}
STRING_FEATURES = {'ai.knowledge.bm25.base-url', 'ai.knowledge.bm25.index',
                   'ai.ingestion.local-batch-source-kind'}
FEATURE_KEYS = BOOLEAN_FEATURES | INTEGER_FEATURES.keys() | DECIMAL_FEATURES.keys() | STRING_FEATURES


def apply_ai_features(config, features):
    if not isinstance(features, dict):
        raise ValueError('Private features must be an object')
    for key in features:
        if key.startswith('ai.') and key not in FEATURE_KEYS:
            raise ValueError('Unsupported private AI feature key: ' + key)
    selected = {key: features[key] for key in FEATURE_KEYS if key in features}
    for key, value in selected.items():
        if key in BOOLEAN_FEATURES and type(value) is not bool:
            raise ValueError('Expected boolean feature: ' + key)
        if key in INTEGER_FEATURES:
            lower, upper = INTEGER_FEATURES[key]
            if type(value) is not int or not lower <= value <= upper:
                raise ValueError('Invalid integer feature: ' + key)
        if key in DECIMAL_FEATURES:
            lower, upper = DECIMAL_FEATURES[key]
            if type(value) not in (int, float) or not math.isfinite(value) or not lower <= value <= upper:
                raise ValueError('Invalid numeric feature: ' + key)
        if key in STRING_FEATURES and not isinstance(value, str):
            raise ValueError('Expected string feature: ' + key)
    merged = {**config, **selected}
    if merged.get('ai.knowledge.bm25.base-url') not in (None, '', 'http://elasticsearch:9200'):
        raise ValueError('Invalid private BM25 endpoint')
    if not re.fullmatch(r'bookworm-kb-[a-z0-9-]+', merged.get('ai.knowledge.bm25.index', 'bookworm-kb-bm25-v1')):
        raise ValueError('Invalid private BM25 index')
    if merged.get('ai.ingestion.local-batch-source-kind', 'all') not in ('all', 'transcript'):
        raise ValueError('Invalid local GPU backfill source kind')
    if merged.get('ai.runtime.remote-rerank.min-concurrency', 1) > merged.get('ai.runtime.remote-rerank.max-concurrency', 2):
        raise ValueError('Remote rerank concurrency bounds must be ordered')
    if merged.get('ai.ingestion.retry.enabled', False) and merged.get('ai.ingestion.retry.max-attempt-seconds', 120) > merged.get('ai.ingestion.lease-seconds', 180):
        raise ValueError('Retry attempt budget exceeds lease duration')
    if sum(merged.get('ai.knowledge.rrf.' + branch + '-weight', 1.0) for branch in ('vector', 'bm25', 'keyword')) <= 0:
        raise ValueError('At least one RRF weight must be positive')
    config.update(selected)
