package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.client.ChatClient;
import com.peng.tingshu.ai.client.QdrantClient;
import com.peng.tingshu.ai.client.SiliconFlowClient;
import com.peng.tingshu.ai.config.AiProperties;
import com.peng.tingshu.ai.model.KbChunk;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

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
        List<SiliconFlowClient.ChunkCandidate> candidates = vectorRecall(question, config.getCandidateK());
        String mode = "vector";
        if (candidates.isEmpty()) {
            candidates = keywordRecall(question, config.getCandidateK());
            mode = "keyword";
        }
        if (trackId != null && trackId > 0) {
            candidates = candidates.stream().filter(candidate -> !"transcript".equals(candidate.getSourceKind())
                    || trackId.equals(candidate.getSourceId())).toList();
            if (candidates.isEmpty()) {
                try {
                    candidates = knowledgeBaseService.transcriptContext(trackId);
                    if (!candidates.isEmpty()) mode = "transcript-excerpt";
                } catch (RuntimeException failure) {
                    log.warn("当前声音的审核字幕暂不可用");
                }
            }
        }

        List<SiliconFlowClient.ScoredChunk> scored = rerank(question, candidates);
        if (scored.isEmpty()) {
            scored = candidates.stream()
                    .map(candidate -> new SiliconFlowClient.ScoredChunk(candidate,
                            candidate.getVectorScore() == null ? 0.0 : candidate.getVectorScore()))
                    .sorted(Comparator.comparingDouble(SiliconFlowClient.ScoredChunk::getScore).reversed())
                    .toList();
        }

        boolean needHyde = "vector".equals(mode) && siliconFlowClient.isEmbeddingConfigured() && shouldUseHyde(scored, config);
        boolean hydeUsed = false;
        if (needHyde && config.getHydeMaxCalls() != null && config.getHydeMaxCalls() > 0) {
            String hypothetical = generateHypotheticalAnswer(question);
            if (StringUtils.hasText(hypothetical)) {
                hydeUsed = true;
                List<SiliconFlowClient.ChunkCandidate> hydeCandidates =
                        vectorRecall(question + " " + hypothetical, config.getCandidateK());
                if (!hydeCandidates.isEmpty()) {
                    List<SiliconFlowClient.ScoredChunk> hydeScored = rerank(question, hydeCandidates);
                    scored = merge(scored, hydeScored);
                }
            }
        }

        List<SiliconFlowClient.ScoredChunk> top = dynamicTopK(scored, config);
        if (trackId != null) top = top.stream().filter(item -> !"transcript".equals(item.getCandidate().getSourceKind())
                || trackId.equals(item.getCandidate().getSourceId())).toList();
        try {
            var current = knowledgeBaseService.currentIds(top.stream().map(SiliconFlowClient.ScoredChunk::getCandidate).toList());
            top = top.stream().filter(item -> current.contains(item.getCandidate().getChunkId())).toList();
        } catch (RuntimeException failure) {
            log.warn("知识引用校验不可用，本次不返回知识片段");
            top = List.of();
        }
        return new RetrievalResult(top, mode, hydeUsed);
    }

    private List<SiliconFlowClient.ChunkCandidate> vectorRecall(String question, int limit) {
        if (!siliconFlowClient.isEmbeddingConfigured() || !qdrantClient.isAvailable()) {
            return new ArrayList<>();
        }
        float[] vector = siliconFlowClient.embedOne(question);
        if (vector == null) {
            return new ArrayList<>();
        }
        List<QdrantClient.Hit> hits = qdrantClient.search(vector, limit);
        try {
            return knowledgeBaseService.vectorCandidates(hits);
        } catch (RuntimeException failure) {
            log.warn("知识有效版本读取不可用，降级检索");
            return List.of();
        }
    }

    private List<SiliconFlowClient.ChunkCandidate> keywordRecall(String question, int limit) {
        try {
            return knowledgeBaseService.keywordCandidates(question, limit);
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
        return siliconFlowClient.rerank(question, candidates);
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

    private List<SiliconFlowClient.ScoredChunk> merge(List<SiliconFlowClient.ScoredChunk> first,
                                                      List<SiliconFlowClient.ScoredChunk> second) {
        List<SiliconFlowClient.ScoredChunk> merged = new ArrayList<>(first);
        java.util.Map<Long, Double> existing = new java.util.HashMap<>();
        for (SiliconFlowClient.ScoredChunk item : first) {
            existing.put(item.getCandidate().getChunkId(), item.getScore());
        }
        for (SiliconFlowClient.ScoredChunk item : second) {
            Long chunkId = item.getCandidate().getChunkId();
            if (existing.containsKey(chunkId)) {
                continue;
            }
            existing.put(chunkId, item.getScore());
            merged.add(item);
        }
        merged.sort(Comparator.comparingDouble(SiliconFlowClient.ScoredChunk::getScore).reversed());
        return merged;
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

        public RetrievalResult(List<SiliconFlowClient.ScoredChunk> chunks, String mode, boolean hydeUsed) {
            this.chunks = chunks;
            this.mode = mode;
            this.hydeUsed = hydeUsed;
        }
    }
}
