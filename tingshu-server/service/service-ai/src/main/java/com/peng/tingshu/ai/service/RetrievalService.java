package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.client.ChatClient;
import com.peng.tingshu.ai.client.QdrantClient;
import com.peng.tingshu.ai.client.SiliconFlowClient;
import com.peng.tingshu.ai.config.AiProperties;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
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
        AiProperties.Retrieval config = properties.getRetrieval();
        int limit = Math.min(100, Math.max(1, config.getCandidateK()));
        List<SiliconFlowClient.ChunkCandidate> vectors = vectorRecall(question, limit, trackId);
        List<SiliconFlowClient.ChunkCandidate> keywords = keywordRecall(question, limit, trackId);
        String mode = vectors.isEmpty() ? "keyword" : keywords.isEmpty() ? "vector" : "hybrid";
        List<List<SiliconFlowClient.ChunkCandidate>> branches = new ArrayList<>();
        branches.add(vectors);
        branches.add(keywords);
        List<SiliconFlowClient.ScoredChunk> fused = fuse(branches, limit);
        if (fused.isEmpty() && trackId != null && trackId > 0) {
            try {
                var excerpt = knowledgeBaseService.transcriptContext(trackId);
                if (!excerpt.isEmpty()) {
                    fused = fuse(List.of(excerpt), limit);
                    mode = "transcript-excerpt";
                }
            } catch (RuntimeException failure) {
                log.warn("当前声音的审核字幕暂不可用");
            }
        }
        Ranking ranking = rank(question, fused);
        boolean needHyde = !vectors.isEmpty() && ranking.reranked() && shouldUseHyde(ranking.chunks(), config);
        boolean hydeUsed = false;
        if (needHyde && chatClient.isConfigured() && config.getHydeMaxCalls() != null && config.getHydeMaxCalls() > 0) {
            String hypothetical = generateHypotheticalAnswer(question);
            if (StringUtils.hasText(hypothetical)) {
                hydeUsed = true;
                List<SiliconFlowClient.ChunkCandidate> hydeCandidates =
                        vectorRecall(question + " " + hypothetical, limit, trackId);
                if (!hydeCandidates.isEmpty()) {
                    branches.add(hydeCandidates);
                    Ranking expanded = rank(question, fuse(branches, limit));
                    if (expanded.reranked()) ranking = expanded;
                }
            }
        }

        List<SiliconFlowClient.ScoredChunk> available = ranking.chunks();
        if (trackId != null) available = available.stream().filter(item -> (!"transcript".equals(item.getCandidate().getSourceKind()) && !"track".equals(item.getCandidate().getSourceKind()))
                || trackId.equals(item.getCandidate().getSourceId())).toList();
        try {
            var current = knowledgeBaseService.currentIds(available.stream().map(SiliconFlowClient.ScoredChunk::getCandidate).toList());
            available = available.stream().filter(item -> current.contains(item.getCandidate().getChunkId())).toList();
        } catch (RuntimeException failure) {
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
        return new RetrievalResult(top, mode, hydeUsed, ranking.reranked() && !top.isEmpty());
    }

    private List<SiliconFlowClient.ChunkCandidate> vectorRecall(String question, int limit, Long trackId) {
        if (!siliconFlowClient.isEmbeddingConfigured() || !qdrantClient.isAvailable()) {
            return new ArrayList<>();
        }
        float[] vector = siliconFlowClient.embedOne(question);
        if (vector == null) {
            return new ArrayList<>();
        }
        try {
            List<SiliconFlowClient.ChunkCandidate> candidates = new ArrayList<>();
            for (int page = 0; page < 2 && candidates.size() < limit; page++) {
                var hits = qdrantClient.search(vector, limit, trackId, page * limit);
                candidates.addAll(knowledgeBaseService.vectorCandidates(hits));
                if (hits.size() < limit) break;
            }
            return candidates.stream().collect(java.util.stream.Collectors.toMap(SiliconFlowClient.ChunkCandidate::getChunkId,
                    candidate -> candidate, (first, second) -> first, LinkedHashMap::new)).values().stream().limit(limit).toList();
        } catch (RuntimeException failure) {
            log.warn("知识有效版本读取不可用，降级检索");
            return List.of();
        }
    }

    private List<SiliconFlowClient.ChunkCandidate> keywordRecall(String question, int limit, Long trackId) {
        try {
            return knowledgeBaseService.keywordCandidates(question, limit, trackId);
        } catch (RuntimeException failure) {
            log.warn("关键词知识库不可用，本次仅使用实时业务工具");
            return List.of();
        }
    }

    private List<SiliconFlowClient.ScoredChunk> rerank(String question,
                                                       List<SiliconFlowClient.ChunkCandidate> candidates) {
        if (!siliconFlowClient.isRerankConfigured() || candidates.isEmpty()) {
            return new ArrayList<>();
        }
        try {
            return siliconFlowClient.rerank(question, candidates);
        } catch (RuntimeException failure) {
            log.warn("重排结果暂不可用，保留召回顺序");
            return List.of();
        }
    }

    private Ranking rank(String question, List<SiliconFlowClient.ScoredChunk> fused) {
        var scored = rerank(question, fused.stream().map(SiliconFlowClient.ScoredChunk::getCandidate).toList());
        return scored.isEmpty() ? new Ranking(fused, false) : new Ranking(scored, true);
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
        String prompt = "请以平台客服口径，针对下面的问题写一段 120 字以内的假设性回答，只输出回答正文：\n" + question;
        return chatClient.chat("你是恋上听书平台的客服知识助手。", prompt);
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

        public RetrievalResult(List<SiliconFlowClient.ScoredChunk> chunks, String mode, boolean hydeUsed, boolean generationAllowed) {
            this.chunks = chunks;
            this.mode = mode;
            this.hydeUsed = hydeUsed;
            this.generationAllowed = generationAllowed;
        }
    }

    private record Ranking(List<SiliconFlowClient.ScoredChunk> chunks, boolean reranked) {}
}
