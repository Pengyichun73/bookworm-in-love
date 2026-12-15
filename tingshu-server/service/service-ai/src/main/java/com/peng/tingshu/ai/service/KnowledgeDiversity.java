package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.client.SiliconFlowClient.ScoredChunk;
import com.peng.tingshu.ai.config.KnowledgeRetrievalProperties;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.*;

@Component
public class KnowledgeDiversity {
    private final KnowledgeRetrievalProperties config;

    public KnowledgeDiversity(KnowledgeRetrievalProperties config) {
        this.config = config;
    }

    public List<ScoredChunk> select(List<ScoredChunk> ranked, int limit) {
        return select(ranked, limit, Map.of());
    }

    public List<ScoredChunk> select(List<ScoredChunk> ranked, int limit, Map<Long, String> groups) {
        if (!config.getDiversity().isEnabled() || ranked.isEmpty()) return ranked.stream().limit(limit).toList();
        Map<String, ScoredChunk> unique = new LinkedHashMap<>();
        for (var item : ranked) {
            var candidate = item.getCandidate();
            String key = groups.getOrDefault(candidate.getChunkId(), candidate.getSourceKind() + ":" + candidate.getSourceId()
                    + ":" + KnowledgeText.contentGroupKey(candidate.getTitle(), candidate.getContent()));
            unique.putIfAbsent(key, item);
        }
        List<ScoredChunk> candidates = new ArrayList<>(unique.values());
        List<Set<String>> features = candidates.stream().map(item -> shingles(item.getCandidate().getContent())).toList();
        List<Integer> selected = new ArrayList<>();
        boolean[] chosen = new boolean[candidates.size()];
        double[] maximumSimilarity = new double[candidates.size()];
        Map<String, Integer> selectedBySource = new HashMap<>();
        double weight = config.getDiversity().getRelevanceWeight();
        while (selected.size() < Math.min(limit, candidates.size())) {
            int best = -1;
            double bestValue = Double.NEGATIVE_INFINITY;
            for (int index = 0; index < candidates.size(); index++) {
                if (chosen[index]) continue;
                var candidate = candidates.get(index).getCandidate();
                String source = sourceGroup(candidate, groups);
                if (selectedBySource.getOrDefault(source, 0) >= config.getDiversity().getMaxPerSource()) continue;
                double relevance = 1.0 - (double) index / Math.max(1, candidates.size());
                double value = weight * relevance - (1 - weight) * maximumSimilarity[index];
                if (value > bestValue) {
                    bestValue = value;
                    best = index;
                }
            }
            if (best < 0) break;
            selected.add(best);
            chosen[best] = true;
            for (int index = 0; index < candidates.size(); index++) {
                if (!chosen[index]) maximumSimilarity[index] = Math.max(maximumSimilarity[index], jaccard(features.get(index), features.get(best)));
            }
            var candidate = candidates.get(best).getCandidate();
            selectedBySource.merge(sourceGroup(candidate, groups), 1, Integer::sum);
        }
        return selected.stream().map(candidates::get).toList();
    }

    private static String sourceGroup(com.peng.tingshu.ai.client.SiliconFlowClient.ChunkCandidate candidate, Map<Long, String> groups) {
        String group = groups.get(candidate.getChunkId());
        return group == null ? candidate.getSourceKind() + ":" + candidate.getSourceId() : group.substring(0, group.lastIndexOf(':'));
    }

    private static Set<String> shingles(String content) {
        int[] points = Normalizer.normalize(content, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", " ").trim().codePoints().limit(4096).toArray();
        Set<String> result = new HashSet<>();
        int width = Math.min(3, points.length);
        if (width == 0) return result;
        for (int start = 0; start <= points.length - width; start++) result.add(new String(points, start, width));
        return result;
    }

    private static double jaccard(Set<String> first, Set<String> second) {
        if (first.isEmpty() || second.isEmpty()) return 0;
        long intersection = first.stream().filter(second::contains).count();
        return (double) intersection / (first.size() + second.size() - intersection);
    }
}
