package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.prompt.PromptTemplate;
import com.peng.tingshu.ai.client.ChatClient;
import com.peng.tingshu.ai.client.QdrantClient;
import com.peng.tingshu.ai.client.SiliconFlowClient;
import com.peng.tingshu.ai.config.AiProperties;
import com.peng.tingshu.ai.config.KnowledgeRetrievalProperties;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.function.Function;

@Slf4j
@Service
public class RetrievalService {

    private final AiProperties properties;
    private final SiliconFlowClient siliconFlowClient;
    private final QdrantClient qdrantClient;
    private final ChatClient chatClient;
    private final KnowledgeBaseService knowledgeBaseService;
    private final RetrievalDagExecutor dagExecutor;
    private final KnowledgeRetrievalProperties knowledgeConfig;
    private final KnowledgeChunker chunker;
    private final AiKnowledgeMetrics metrics;
    @org.springframework.beans.factory.annotation.Autowired
    private com.peng.tingshu.ai.client.LocalEmbeddingClient localEmbeddingClient;
    @org.springframework.beans.factory.annotation.Autowired
    private KnowledgeDiversity diversity;

    public RetrievalService(AiProperties properties,
                            SiliconFlowClient siliconFlowClient,
                            QdrantClient qdrantClient,
                            ChatClient chatClient,
                            KnowledgeBaseService knowledgeBaseService,
                            RetrievalDagExecutor dagExecutor,
                            KnowledgeRetrievalProperties knowledgeConfig,
                            KnowledgeChunker chunker,
                            AiKnowledgeMetrics metrics) {
        this.properties = properties;
        this.siliconFlowClient = siliconFlowClient;
        this.qdrantClient = qdrantClient;
        this.chatClient = chatClient;
        this.knowledgeBaseService = knowledgeBaseService;
        this.dagExecutor = dagExecutor;
        this.knowledgeConfig = knowledgeConfig;
        this.chunker = chunker;
        this.metrics = metrics;
    }

    public RetrievalResult retrieve(String question) {
        return retrieve(question, null);
    }

    public RetrievalResult retrieve(String question, Long trackId) {
        return retrieve(question, trackId, true);
    }

    public RetrievalResult retrieve(String question, Long trackId, boolean allowHyde) {
        return retrieve(question, trackId, allowHyde, chunks -> PromptTemplate.CHAT_SYSTEM.text() + "\n"
                + PromptTemplate.CHAT_USER.render(Map.of("history", "", "business", "（无）", "question", question,
                "knowledge", renderKnowledge(chunks))));
    }

    public RetrievalResult retrieve(String question, Long trackId, boolean allowHyde,
                                    Function<List<SiliconFlowClient.ScoredChunk>, String> promptRenderer) {
        return retrieve(question, trackId, allowHyde, promptRenderer, false);
    }

    RetrievalResult retrieveSongCandidates(String term) {
        return retrieve(term, null, false, RetrievalService::renderKnowledge, true);
    }

    private RetrievalResult retrieve(String question, Long trackId, boolean allowHyde,
                                     Function<List<SiliconFlowClient.ScoredChunk>, String> promptRenderer, boolean songsOnly) {
        AiProperties.Retrieval config = properties.getRetrieval();
        int limit = Math.min(100, Math.max(1, config.getCandidateK()));
        Map<String, QueryOutcome> stages = new LinkedHashMap<>();
        var branchesResult = dagExecutor.run(() -> vectorRecall(question, limit, trackId),
                () -> bm25Recall(question, limit, trackId), () -> keywordRecall(question, limit, trackId));
        var vectorResult = branchesResult.vector();
        var bm25Result = branchesResult.bm25();
        var keywordResult = branchesResult.keyword();
        stages.put("vector", vectorResult.outcome());
        stages.put("bm25", bm25Result.outcome());
        stages.put("keyword", keywordResult.outcome());
        List<SiliconFlowClient.ChunkCandidate> vectors = vectorResult.value();
        List<SiliconFlowClient.ChunkCandidate> bm25 = bm25Result.value();
        List<SiliconFlowClient.ChunkCandidate> keywords = keywordResult.value();
        // 在融合截断和重排前收窄候选，避免 FAQ、专辑和字幕占用曲目名额。
        if (songsOnly) {
            vectors = SongCandidateEvidence.tracks(question, vectors);
            bm25 = SongCandidateEvidence.tracks(question, bm25);
            keywords = SongCandidateEvidence.tracks(question, keywords);
        }
        int matchedBranches = (vectors.isEmpty() ? 0 : 1) + (bm25.isEmpty() ? 0 : 1) + (keywords.isEmpty() ? 0 : 1);
        String mode = matchedBranches > 1 ? "hybrid" : !vectors.isEmpty() ? "vector" : !bm25.isEmpty() ? "bm25" : "keyword";
        List<RankedBranch> branches = new ArrayList<>();
        var rrf = knowledgeConfig.getRrf();
        branches.add(new RankedBranch(vectors, rrf.getVectorWeight()));
        branches.add(new RankedBranch(bm25, rrf.getBm25Weight()));
        branches.add(new RankedBranch(keywords, rrf.getKeywordWeight()));
        List<SiliconFlowClient.ScoredChunk> fused = fuseWeighted(branches, limit);
        if (fused.isEmpty() && trackId != null && trackId > 0) {
            try {
                var excerpt = knowledgeBaseService.transcriptContext(trackId);
                stages.put("transcript", excerpt.isEmpty() ? QueryOutcome.EMPTY : QueryOutcome.MATCH);
                if (!excerpt.isEmpty()) {
                    fused = fuseWeighted(List.of(new RankedBranch(excerpt, 1.0)), limit);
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
        AiExecution execution = AiExecution.current();
        int hydeCalls = 2 + (siliconFlowClient.isEmbeddingConfigured() && qdrantClient.isAvailable() ? 1 : 0);
        if (needHyde && execution != null && execution.remainingProviderCalls() < hydeCalls + 1) {
            needHyde = false;
            stages.put("hyde", QueryOutcome.NOT_APPLICABLE);
            metrics.add("retrieval.hyde.answer_budget_reserved", 1);
            log.info("跳过可选 HyDE reason=reserved_final_answer_budget");
        }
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
                    branches.add(new RankedBranch(hydeCandidates, rrf.getVectorWeight()));
                    var expandedFusion = fuseWeighted(branches, limit);
                    Ranking expanded = rank(question, expandedFusion);
                    stages.put("hyde-rerank", expanded.outcome());
                    if (expanded.reranked()) {
                        fused = expandedFusion;
                        ranking = expanded;
                    }
                }
            }
        }

        List<SiliconFlowClient.ScoredChunk> available = ranking.chunks();
        if (trackId != null) available = available.stream().filter(item -> (!"transcript".equals(item.getCandidate().getSourceKind()) && !"track".equals(item.getCandidate().getSourceKind()))
                || trackId.equals(item.getCandidate().getSourceId())).toList();
        Map<Long, String> contentGroups = Map.of();
        try {
            contentGroups = knowledgeBaseService.currentContentGroups(available.stream().map(SiliconFlowClient.ScoredChunk::getCandidate).toList());
            var current = contentGroups.keySet();
            stages.put("source", available.isEmpty() ? QueryOutcome.NOT_APPLICABLE
                    : current.size() < available.size() ? QueryOutcome.SOURCE_INVALID : QueryOutcome.MATCH);
            available = available.stream().filter(item -> current.contains(item.getCandidate().getChunkId())).toList();
        } catch (RuntimeException failure) {
            QueryOutcome.checkCancellation();
            stages.put("source", sourceFailure(failure));
            log.warn("知识引用校验不可用，本次不返回知识片段");
            available = List.of();
        }
        if (songsOnly) {
            var seenTracks = new HashSet<Long>();
            available = available.stream().filter(item -> seenTracks.add(item.getCandidate().getSourceId())).toList();
        }
        List<SiliconFlowClient.ScoredChunk> top;
        if (ranking.reranked()) {
            available = available.stream().filter(item -> item.getScore() >= config.getMinScore()).toList();
            top = dynamicTopK(available, config);
        } else {
            top = available.stream().limit(Math.max(1, config.getFinalTopK())).toList();
        }
        int selectionLimit = top.size();
        List<SiliconFlowClient.ScoredChunk> diversityPool = available.stream()
                .limit(knowledgeConfig.getDiversity().isEnabled() ? 200 : selectionLimit).toList();
        top = diversity.select(diversityPool, selectionLimit, contentGroups);
        stages.put("diversity", knowledgeConfig.getDiversity().isEnabled()
                ? top.isEmpty() ? QueryOutcome.EMPTY : QueryOutcome.MATCH : QueryOutcome.NOT_APPLICABLE);
        log.info("知识候选选择 fused={}, verified={}, selectionPool={}, selected={}, diversityEnabled={}",
                fused.size(), available.size(), diversityPool.size(), top.size(), knowledgeConfig.getDiversity().isEnabled());
        var windowSettings = knowledgeConfig.getWindowExpansion();
        if (!songsOnly && windowSettings.isEnabled() && !top.isEmpty()) {
            if (!chunker.tokenizerAvailable()) {
                stages.put("context-window", QueryOutcome.CONFIGURATION_MISSING);
            } else {
                try {
                    var originalTop = top;
                    var windowResult = expandWindows(originalTop, windowSettings.getNeighborsPerSide(), windowSettings.getMaxTokens(),
                            windowSettings.getMaxTokenChecks(), promptRenderer);
                    stages.put("context-window", windowResult.expanded() == 0 ? QueryOutcome.EMPTY : QueryOutcome.MATCH);
                    metrics.add("retrieval.window.calls", 1);
                    metrics.add("retrieval.window.expanded", windowResult.expanded());
                    metrics.add("retrieval.window.token_checks", windowResult.checks());
                    metrics.add("retrieval.window.prompt_tokens_before", windowResult.tokensBefore());
                    metrics.add("retrieval.window.prompt_tokens_after", windowResult.tokensAfter());
                    if (windowResult.budgetExceeded()) metrics.add("retrieval.window.budget_exceeded", 1);
                    try {
                        var current = knowledgeBaseService.currentIds(windowResult.chunks().stream()
                                .map(SiliconFlowClient.ScoredChunk::getCandidate).toList());
                        top = windowResult.chunks().stream().filter(item -> current.contains(item.getCandidate().getChunkId())).toList();
                        if (top.size() < windowResult.chunks().size()) stages.put("source", QueryOutcome.SOURCE_INVALID);
                    } catch (RuntimeException failure) {
                        QueryOutcome.checkCancellation();
                        stages.put("source", sourceFailure(failure));
                        top = List.of();
                    }
                } catch (KnowledgeSourceException failure) {
                    stages.put("source", failure.outcome());
                    stages.put("context-window", failure.outcome());
                    top = List.of();
                } catch (RuntimeException failure) {
                    QueryOutcome.checkCancellation();
                    stages.put("context-window", QueryOutcome.DEPENDENCY_UNAVAILABLE);
                    log.warn("检索上下文窗口暂不可用，保留原始命中片段");
                    top = diversity.select(diversityPool, selectionLimit, contentGroups);
                }
            }
        }
        QueryOutcome outcome = outcome(top, ranking, stages);
        log.info("知识检索完成 outcome={}, stages={}", outcome, stages);
        var result = new RetrievalResult(top, mode, hydeUsed, ranking.reranked() && !top.isEmpty(), outcome,
                stages, traceCandidates(top, fused, ranking));
        if (execution != null) execution.recordRetrieval(result);
        return result;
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

    private QueryResult<List<SiliconFlowClient.ChunkCandidate>> bm25Recall(String question, int limit, Long trackId) {
        try {
            return knowledgeBaseService.bm25Candidates(question, limit, trackId);
        } catch (RuntimeException failure) {
            QueryOutcome.checkCancellation();
            log.warn("BM25知识来源校验暂不可用");
            return new QueryResult<>(List.of(), sourceFailure(failure));
        }
    }

    public static String renderKnowledge(List<SiliconFlowClient.ScoredChunk> chunks) {
        StringBuilder knowledge = new StringBuilder();
        for (int index = 0; index < chunks.size(); index++) {
            knowledge.append('【').append('K').append(index + 1).append("】")
                    .append(KnowledgeGovernance.describe(chunks.get(index).getCandidate())).append("\n\n");
        }
        return knowledge.toString();
    }

    private WindowResult expandWindows(List<SiliconFlowClient.ScoredChunk> ranked, int radius, int maxTokens,
                                       int maximumChecks, Function<List<SiliconFlowClient.ScoredChunk>, String> promptRenderer) {
        int budget = maxTokens - 64;
        int tokensBefore = chunker.countTokens(promptRenderer.apply(ranked));
        if (tokensBefore > budget) return new WindowResult(ranked, 0, 1, tokensBefore, tokensBefore, true);
        var centers = ranked.stream().map(SiliconFlowClient.ScoredChunk::getCandidate).toList();
        var neighbors = knowledgeBaseService.neighboringChunks(centers, radius);
        List<SiliconFlowClient.ScoredChunk> expanded = new ArrayList<>(ranked);
        int changed = 0;
        int checks = 1;
        int currentTokens = tokensBefore;
        boolean budgetExceeded = false;
        for (int centerPosition = 0; centerPosition < ranked.size() && checks < maximumChecks; centerPosition++) {
            var scored = ranked.get(centerPosition);
            var center = scored.getCandidate();
            var window = neighbors.getOrDefault(center.getChunkId(), List.of());
            int centerIndex = -1;
            for (int index = 0; index < window.size(); index++) {
                if (center.getChunkId().equals(window.get(index).getChunkId())) {
                    centerIndex = index;
                    break;
                }
            }
            if (centerIndex < 0) {
                continue;
            }
            String content = windowBody(center);
            boolean leftAvailable = true;
            boolean rightAvailable = true;
            for (int distance = 1; distance <= radius && checks < maximumChecks; distance++) {
                if (leftAvailable && checks < maximumChecks) {
                    int index = centerIndex - distance;
                    if (index < 0) leftAvailable = false;
                    else {
                        String candidate = merge(windowBody(window.get(index)), content, "transcript".equals(center.getSourceKind()));
                        expanded.set(centerPosition, replaceContent(scored, candidate));
                        checks++;
                        int tokenCount = chunker.countTokens(promptRenderer.apply(expanded));
                        if (tokenCount <= budget) {
                            content = candidate;
                            currentTokens = tokenCount;
                        }
                        else {
                            budgetExceeded = true;
                            expanded.set(centerPosition, replaceContent(scored, content));
                            leftAvailable = false;
                        }
                    }
                }
                if (rightAvailable && checks < maximumChecks) {
                    int index = centerIndex + distance;
                    if (index >= window.size()) rightAvailable = false;
                    else {
                        String candidate = merge(content, windowBody(window.get(index)), "transcript".equals(center.getSourceKind()));
                        expanded.set(centerPosition, replaceContent(scored, candidate));
                        checks++;
                        int tokenCount = chunker.countTokens(promptRenderer.apply(expanded));
                        if (tokenCount <= budget) {
                            content = candidate;
                            currentTokens = tokenCount;
                        }
                        else {
                            budgetExceeded = true;
                            expanded.set(centerPosition, replaceContent(scored, content));
                            rightAvailable = false;
                        }
                    }
                }
            }
            if (content.equals(windowBody(center))) {
                expanded.set(centerPosition, scored);
                continue;
            }
            changed++;
        }
        return new WindowResult(expanded, changed, checks, tokensBefore, currentTokens, budgetExceeded);
    }

    private static String stripTitle(SiliconFlowClient.ChunkCandidate candidate) {
        String content = candidate.getContent();
        String prefix = candidate.getTitle() == null ? "" : candidate.getTitle() + "\n";
        return !prefix.isEmpty() && content.startsWith(prefix) ? content.substring(prefix.length()) : content;
    }

    private static String windowBody(SiliconFlowClient.ChunkCandidate candidate) {
        String content = stripTitle(candidate);
        return "transcript".equals(candidate.getSourceKind())
                ? content.replaceFirst("^审核字幕；专辑ID=\\d+；声音ID=\\d+；版本=\\d+\\r?\\n", "") : content;
    }

    private static SiliconFlowClient.ScoredChunk replaceContent(SiliconFlowClient.ScoredChunk scored, String content) {
        var candidate = scored.getCandidate();
        String originalBody = stripTitle(candidate);
        String body = windowBody(candidate);
        String header = originalBody.substring(0, originalBody.length() - body.length());
        String title = candidate.getTitle() == null || candidate.getTitle().isBlank() ? "" : candidate.getTitle() + "\n";
        var replacement = new SiliconFlowClient.ChunkCandidate(candidate.getChunkId(), candidate.getRevisionId(), title + header + content,
                candidate.getTitle(), candidate.getVectorScore());
        replacement.setSourceKind(candidate.getSourceKind());
        replacement.setSourceId(candidate.getSourceId());
        return new SiliconFlowClient.ScoredChunk(replacement, scored.getScore());
    }

    private static String merge(String before, String after, boolean preserveLines) {
        if (before.isEmpty()) return after;
        if (after.isEmpty()) return before;
        int[] prefix = new int[after.length()];
        for (int index = 1, length = 0; index < after.length();) {
            if (after.charAt(index) == after.charAt(length)) prefix[index++] = ++length;
            else if (length > 0) length = prefix[length - 1];
            else prefix[index++] = 0;
        }
        int matched = 0;
        int start = Math.max(0, before.length() - after.length());
        for (int index = start; index < before.length(); index++) {
            char value = before.charAt(index);
            while (matched > 0 && value != after.charAt(matched)) matched = prefix[matched - 1];
            if (value == after.charAt(matched)) matched++;
            if (matched == after.length() && index + 1 < before.length()) matched = prefix[matched - 1];
        }
        if (preserveLines && matched > 0 && (after.charAt(matched - 1) != '\n'
                || before.length() > matched && before.charAt(before.length() - matched - 1) != '\n')) matched = 0;
        String suffix = after.substring(matched);
        if (suffix.isEmpty()) return before;
        return before + (matched > 0 || before.endsWith("\n") || suffix.startsWith("\n") ? "" : "\n") + suffix;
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
        return fuseWeighted(branches.stream().map(branch -> new RankedBranch(branch, 1.0)).toList(), limit);
    }

    private List<SiliconFlowClient.ScoredChunk> fuseWeighted(List<RankedBranch> branches, int limit) {
        Map<String, SiliconFlowClient.ChunkCandidate> candidates = new LinkedHashMap<>();
        Map<String, Double> scores = new LinkedHashMap<>();
        int rankConstant = knowledgeConfig.getRrf().getRankConstant();
        for (var branch : branches) {
            if (branch.weight() <= 0) continue;
            var seen = new HashSet<String>();
            int position = 0;
            for (var candidate : branch.candidates()) {
                String key = candidate.getSourceKind() + ":" + candidate.getSourceId() + ":" + KnowledgeText.hash(candidate.getContent());
                if (!seen.add(key)) continue;
                position++;
                candidates.putIfAbsent(key, candidate);
                scores.merge(key, branch.weight() / (rankConstant + position), Double::sum);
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
        private final List<CandidateTrace> candidates;
        private final String mode;
        private final boolean hydeUsed;
        private final boolean generationAllowed;
        private final QueryOutcome outcome;
        private final Map<String, QueryOutcome> stages;

        public RetrievalResult(List<SiliconFlowClient.ScoredChunk> chunks, String mode, boolean hydeUsed, boolean generationAllowed,
                               QueryOutcome outcome, Map<String, QueryOutcome> stages) {
            this(chunks, mode, hydeUsed, generationAllowed, outcome, stages, List.of());
        }

        public RetrievalResult(List<SiliconFlowClient.ScoredChunk> chunks, String mode, boolean hydeUsed, boolean generationAllowed,
                               QueryOutcome outcome, Map<String, QueryOutcome> stages, List<CandidateTrace> candidates) {
            this.chunks = chunks;
            this.mode = mode;
            this.hydeUsed = hydeUsed;
            this.generationAllowed = generationAllowed;
            this.outcome = outcome;
            this.stages = Map.copyOf(stages);
            this.candidates = List.copyOf(candidates);
        }
    }

    public record CandidateTrace(Long candidateId, String sourceKind, Long sourceId, Long revisionId,
                                 int selectedRank, Double rrfScore, Integer rerankRank, Double rerankScore) {}

    private List<CandidateTrace> traceCandidates(List<SiliconFlowClient.ScoredChunk> selected,
                                                  List<SiliconFlowClient.ScoredChunk> fused, Ranking ranking) {
        Map<Long, Double> scores = new LinkedHashMap<>();
        for (var item : fused) scores.put(item.getCandidate().getChunkId(), item.getScore());
        Map<Long, Integer> ranks = new LinkedHashMap<>();
        if (ranking.reranked()) {
            for (var item : ranking.chunks()) ranks.put(item.getCandidate().getChunkId(), ranks.size() + 1);
        }
        List<CandidateTrace> traces = new ArrayList<>();
        for (var item : selected) {
            var candidate = item.getCandidate();
            Long id = candidate.getChunkId();
            traces.add(new CandidateTrace(id, candidate.getSourceKind(), candidate.getSourceId(),
                    candidate.getRevisionId(), traces.size() + 1, scores.get(id), ranks.get(id),
                    ranking.reranked() ? item.getScore() : null));
        }
        return traces;
    }

    private record Ranking(List<SiliconFlowClient.ScoredChunk> chunks, boolean reranked, QueryOutcome outcome) {}
    private record RankedBranch(List<SiliconFlowClient.ChunkCandidate> candidates, double weight) {}
    private record WindowResult(List<SiliconFlowClient.ScoredChunk> chunks, int expanded, int checks,
                                int tokensBefore, int tokensAfter, boolean budgetExceeded) {}
}
