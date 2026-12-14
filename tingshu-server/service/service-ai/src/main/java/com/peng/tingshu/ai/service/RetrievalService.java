package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.prompt.PromptTemplate;
import com.peng.tingshu.ai.client.ChatClient;
import com.peng.tingshu.ai.client.QdrantClient;
import com.peng.tingshu.ai.client.SiliconFlowClient;
import com.peng.tingshu.ai.config.AiProperties;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.Map;

@Slf4j
@Service
public class RetrievalService {

    private final AiProperties properties;
    private final SiliconFlowClient siliconFlowClient;
    private final QdrantClient qdrantClient;
    private final ChatClient chatClient;
    private final KnowledgeBaseService knowledgeBaseService;
    @org.springframework.beans.factory.annotation.Autowired
    private com.peng.tingshu.ai.client.LocalEmbeddingClient localEmbeddingClient;

    public RetrievalService(AiProperties properties,
                            SiliconFlowClient siliconFlowClient,
                            QdrantClient qdrantClient,
                            ChatClient chatClient,
                            KnowledgeBaseService knowledgeBaseService) {
        this.properties = properties;
        this.siliconFlowClient = siliconFlowClient;
        this.qdrantClient = qdrantClient;
        this.chatClient = chatClient;
        this.knowledgeBaseService = knowledgeBaseService;
    }

    public RetrievalResult retrieve(String question) {
        return retrieve(question, null);
    }

    public RetrievalResult retrieve(String question, Long trackId) {
        return retrieve(question, trackId, true);
    }

    public RetrievalResult retrieve(String question, Long trackId, boolean allowHyde) {
        AiProperties.Retrieval config = properties.getRetrieval();
        int limit = Math.min(100, Math.max(1, config.getCandidateK()));
        Map<String, QueryOutcome> stages = new LinkedHashMap<>();
        var vectorResult = vectorRecall(question, limit, trackId);
        var keywordResult = keywordRecall(question, limit, trackId);
        stages.put("vector", vectorResult.outcome());
        stages.put("keyword", keywordResult.outcome());
        List<SiliconFlowClient.ChunkCandidate> vectors = vectorResult.value();
        List<SiliconFlowClient.ChunkCandidate> keywords = keywordResult.value();
        String mode = vectors.isEmpty() ? "keyword" : keywords.isEmpty() ? "vector" : "hybrid";
        List<List<SiliconFlowClient.ChunkCandidate>> branches = new ArrayList<>();
        branches.add(vectors);
        branches.add(keywords);
        List<SiliconFlowClient.ScoredChunk> fused = fuse(branches, limit);
        if (fused.isEmpty() && trackId != null && trackId > 0) {
            try {
                var excerpt = knowledgeBaseService.transcriptContext(trackId);
                stages.put("transcript", excerpt.isEmpty() ? QueryOutcome.EMPTY : QueryOutcome.MATCH);
                if (!excerpt.isEmpty()) {
                    fused = fuse(List.of(excerpt), limit);
                    mode = "transcript-excerpt";
                }
            } catch (RuntimeException failure) {
                QueryOutcome.checkCancellation();
                stages.put("transcript", sourceFailure(failure));
                log.warn("当前声音的审核字幕暂不可用");
            }
        }
        Ranking ranking = rank(question, fused);
        stages.put("rerank", ranking.outcome());
        boolean needHyde = allowHyde && !vectors.isEmpty() && ranking.reranked() && shouldUseHyde(ranking.chunks(), config);
        boolean hydeUsed = false;
        if (needHyde && chatClient.isConfigured() && config.getHydeMaxCalls() != null && config.getHydeMaxCalls() > 0) {
            String hypothetical = null;
            try {
                hypothetical = generateHypotheticalAnswer(question);
                stages.put("hyde", StringUtils.hasText(hypothetical) ? QueryOutcome.MATCH : QueryOutcome.DEPENDENCY_UNAVAILABLE);
            } catch (RuntimeException failure) {
                QueryOutcome.checkCancellation();
                stages.put("hyde", QueryOutcome.DEPENDENCY_UNAVAILABLE);
            }
            if (StringUtils.hasText(hypothetical)) {
                hydeUsed = true;
                var hydeResult =
                        vectorRecall(question + " " + hypothetical, limit, trackId);
                stages.put("hyde-vector", hydeResult.outcome());
                List<SiliconFlowClient.ChunkCandidate> hydeCandidates = hydeResult.value();
                if (!hydeCandidates.isEmpty()) {
                    branches.add(hydeCandidates);
                    Ranking expanded = rank(question, fuse(branches, limit));
                    stages.put("hyde-rerank", expanded.outcome());
                    if (expanded.reranked()) ranking = expanded;
                }
            }
        }

        List<SiliconFlowClient.ScoredChunk> available = ranking.chunks();
        if (trackId != null) available = available.stream().filter(item -> (!"transcript".equals(item.getCandidate().getSourceKind()) && !"track".equals(item.getCandidate().getSourceKind()))
                || trackId.equals(item.getCandidate().getSourceId())).toList();
        try {
            var current = knowledgeBaseService.currentIds(available.stream().map(SiliconFlowClient.ScoredChunk::getCandidate).toList());
            stages.put("source", available.isEmpty() ? QueryOutcome.NOT_APPLICABLE
                    : current.size() < available.size() ? QueryOutcome.SOURCE_INVALID : QueryOutcome.MATCH);
            available = available.stream().filter(item -> current.contains(item.getCandidate().getChunkId())).toList();
        } catch (RuntimeException failure) {
            QueryOutcome.checkCancellation();
            stages.put("source", sourceFailure(failure));
            log.warn("知识引用校验不可用，本次不返回知识片段");
            available = List.of();
        }
        List<SiliconFlowClient.ScoredChunk> top;
        if (ranking.reranked()) {
            available = available.stream().filter(item -> item.getScore() >= config.getMinScore()).toList();
            top = dynamicTopK(available, config);
        } else {
            top = available.stream().limit(Math.max(1, config.getFinalTopK())).toList();
        }
        QueryOutcome outcome = outcome(top, ranking, stages);
        log.info("知识检索完成 outcome={}, stages={}", outcome, stages);
        return new RetrievalResult(top, mode, hydeUsed, ranking.reranked() && !top.isEmpty(), outcome, stages);
    }

    private QueryResult<List<SiliconFlowClient.ChunkCandidate>> vectorRecall(String question, int limit, Long trackId) {
        List<List<SiliconFlowClient.ChunkCandidate>> branches = new ArrayList<>();
        QueryOutcome failure = QueryOutcome.CONFIGURATION_MISSING;
        if (localEmbeddingClient != null && localEmbeddingClient.isConfigured() && qdrantClient.isLocalAvailable()) {
            try {
                var embedded = localEmbeddingClient.embedQuery(question);
                if (!embedded.isEmpty()) {
                    var local = recallVector(embedded.get(0), qdrantClient.local(), limit, trackId);
                    branches.add(local.value());
                    failure = local.outcome();
                } else failure = QueryOutcome.DEPENDENCY_UNAVAILABLE;
            } catch (RuntimeException unavailable) {
                QueryOutcome.checkCancellation();
                failure = QueryOutcome.DEPENDENCY_UNAVAILABLE;
                log.warn("本地向量空间暂不可用，保留其他召回分支");
            }
        }
        var remote = remoteVectorRecall(question, limit, trackId);
        branches.add(remote.value());
        var combined = fuse(branches, limit).stream().map(SiliconFlowClient.ScoredChunk::getCandidate).toList();
        return new QueryResult<>(combined, combined.isEmpty()
                ? remote.outcome() == QueryOutcome.CONFIGURATION_MISSING ? failure : remote.outcome()
                : QueryOutcome.MATCH);
    }

    private QueryResult<List<SiliconFlowClient.ChunkCandidate>> remoteVectorRecall(String question, int limit, Long trackId) {
        if (!siliconFlowClient.isEmbeddingConfigured() || !qdrantClient.isAvailable()) {
            return new QueryResult<>(List.of(), QueryOutcome.CONFIGURATION_MISSING);
        }
        try {
            float[] vector = siliconFlowClient.embedOne(question);
            if (vector == null) return new QueryResult<>(List.of(), QueryOutcome.DEPENDENCY_UNAVAILABLE);
            return recallVector(vector, qdrantClient, limit, trackId);
        } catch (RuntimeException failure) {
            QueryOutcome.checkCancellation();
            log.warn("远程向量空间暂不可用，保留其他召回分支");
            return new QueryResult<>(List.of(), QueryOutcome.DEPENDENCY_UNAVAILABLE);
        }
    }

    private QueryResult<List<SiliconFlowClient.ChunkCandidate>> recallVector(float[] vector, QdrantClient client, int limit, Long trackId) {
        try {
            List<SiliconFlowClient.ChunkCandidate> candidates = new ArrayList<>();
            for (int page = 0; page < 2 && candidates.size() < limit; page++) {
                var hits = client.search(vector, limit, trackId, page * limit);
                try {
                    candidates.addAll(knowledgeBaseService.vectorCandidates(hits));
                } catch (RuntimeException failure) {
                    QueryOutcome.checkCancellation();
                    return new QueryResult<>(List.of(), sourceFailure(failure));
                }
                if (hits.size() < limit) break;
            }
            var distinct = candidates.stream().collect(java.util.stream.Collectors.toMap(SiliconFlowClient.ChunkCandidate::getChunkId,
                    candidate -> candidate, (first, second) -> first, LinkedHashMap::new)).values().stream().limit(limit).toList();
            return new QueryResult<>(distinct, distinct.isEmpty() ? QueryOutcome.EMPTY : QueryOutcome.MATCH);
        } catch (RuntimeException failure) {
            QueryOutcome.checkCancellation();
            log.warn("知识有效版本读取不可用，降级检索");
            return new QueryResult<>(List.of(), QueryOutcome.DEPENDENCY_UNAVAILABLE);
        }
    }

    private QueryResult<List<SiliconFlowClient.ChunkCandidate>> keywordRecall(String question, int limit, Long trackId) {
        try {
            var candidates = knowledgeBaseService.keywordCandidates(question, limit, trackId);
            return new QueryResult<>(candidates, candidates.isEmpty() ? QueryOutcome.EMPTY : QueryOutcome.MATCH);
        } catch (RuntimeException failure) {
            QueryOutcome.checkCancellation();
            log.warn("关键词知识库不可用，本次仅使用实时业务工具");
            return new QueryResult<>(List.of(), sourceFailure(failure));
        }
    }

    private Ranking rank(String question, List<SiliconFlowClient.ScoredChunk> fused) {
        if (fused.isEmpty()) return new Ranking(fused, false, QueryOutcome.NOT_APPLICABLE);
        if (!siliconFlowClient.isRerankConfigured()) return new Ranking(fused, false, QueryOutcome.CONFIGURATION_MISSING);
        try {
            var scored = siliconFlowClient.rerank(question, fused.stream().map(SiliconFlowClient.ScoredChunk::getCandidate).toList());
            return scored.isEmpty() ? new Ranking(fused, false, QueryOutcome.DEPENDENCY_UNAVAILABLE)
                    : new Ranking(scored, true, QueryOutcome.MATCH);
        } catch (RuntimeException failure) {
            QueryOutcome.checkCancellation();
            log.warn("重排结果暂不可用，保留召回顺序");
            return new Ranking(fused, false, QueryOutcome.DEPENDENCY_UNAVAILABLE);
        }
    }

    private QueryOutcome sourceFailure(RuntimeException failure) {
        return failure instanceof KnowledgeSourceException source ? source.outcome() : QueryOutcome.SOURCE_UNAVAILABLE;
    }

    private QueryOutcome outcome(List<SiliconFlowClient.ScoredChunk> top, Ranking ranking, Map<String, QueryOutcome> stages) {
        if (!top.isEmpty()) return ranking.reranked() ? QueryOutcome.MATCH : ranking.outcome();
        for (QueryOutcome failure : List.of(QueryOutcome.SOURCE_UNAVAILABLE, QueryOutcome.SOURCE_INVALID, QueryOutcome.DEPENDENCY_UNAVAILABLE)) {
            if (stages.values().contains(failure)) return failure;
        }
        if (ranking.outcome() == QueryOutcome.CONFIGURATION_MISSING) return QueryOutcome.CONFIGURATION_MISSING;
        return QueryOutcome.EMPTY;
    }

    private boolean shouldUseHyde(List<SiliconFlowClient.ScoredChunk> scored, AiProperties.Retrieval config) {
        if (scored.isEmpty()) {
            return true;
        }
        double maxScore = scored.get(0).getScore();
        long effective = scored.stream()
                .filter(item -> item.getScore() >= config.getMinScore())
                .count();
        return maxScore < config.getMinScore() || effective < config.getMinDocs();
    }

    private String generateHypotheticalAnswer(String question) {
        if (!chatClient.isConfigured()) {
            return null;
        }
        String prompt = PromptTemplate.HYDE_USER.render(Map.of("question", question));
        return chatClient.chat(PromptTemplate.HYDE_SYSTEM.text(), prompt);
    }

    private List<SiliconFlowClient.ScoredChunk> fuse(List<List<SiliconFlowClient.ChunkCandidate>> branches, int limit) {
        Map<String, SiliconFlowClient.ChunkCandidate> candidates = new LinkedHashMap<>();
        Map<String, Double> scores = new LinkedHashMap<>();
        for (var branch : branches) {
            var seen = new HashSet<String>();
            int position = 0;
            for (var candidate : branch) {
                String key = candidate.getSourceKind() + ":" + candidate.getSourceId() + ":" + KnowledgeText.hash(candidate.getContent());
                if (!seen.add(key)) continue;
                position++;
                candidates.putIfAbsent(key, candidate);
                scores.merge(key, 1.0 / (60 + position), Double::sum);
            }
        }
        return scores.entrySet().stream().sorted(Map.Entry.<String, Double>comparingByValue().reversed()).limit(limit)
                .map(entry -> new SiliconFlowClient.ScoredChunk(candidates.get(entry.getKey()), entry.getValue())).toList();
    }

    public void requireCurrent(RetrievalResult result) {
        var candidates = result.getChunks().stream().map(SiliconFlowClient.ScoredChunk::getCandidate).toList();
        var current = knowledgeBaseService.currentIds(candidates);
        if (candidates.stream().anyMatch(candidate -> !current.contains(candidate.getChunkId()))) throw new IllegalStateException("Knowledge source changed");
    }

    private List<SiliconFlowClient.ScoredChunk> dynamicTopK(List<SiliconFlowClient.ScoredChunk> scored,
                                                            AiProperties.Retrieval config) {
        if (scored.isEmpty()) {
            return scored;
        }
        int maxTopK = Math.min(config.getFinalTopK(), scored.size());
        int topK = maxTopK;
        for (int i = 0; i < maxTopK - 1; i++) {
            double current = scored.get(i).getScore();
            double next = scored.get(i + 1).getScore();
            double gap = current - next;
            double relative = gap / (Math.abs(current) + 1e-6);
            if (gap >= config.getGapAbs() || relative >= config.getGapRatio()) {
                topK = i + 1;
                break;
            }
        }
        return new ArrayList<>(scored.subList(0, Math.max(topK, 1)));
    }

    @Getter
    public static class RetrievalResult {
        private final List<SiliconFlowClient.ScoredChunk> chunks;
        private final String mode;
        private final boolean hydeUsed;
        private final boolean generationAllowed;
        private final QueryOutcome outcome;
        private final Map<String, QueryOutcome> stages;

        public RetrievalResult(List<SiliconFlowClient.ScoredChunk> chunks, String mode, boolean hydeUsed, boolean generationAllowed,
                               QueryOutcome outcome, Map<String, QueryOutcome> stages) {
            this.chunks = chunks;
            this.mode = mode;
            this.hydeUsed = hydeUsed;
            this.generationAllowed = generationAllowed;
            this.outcome = outcome;
            this.stages = Map.copyOf(stages);
        }
    }

    private record Ranking(List<SiliconFlowClient.ScoredChunk> chunks, boolean reranked, QueryOutcome outcome) {}
}
