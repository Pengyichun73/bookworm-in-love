package com.peng.tingshu.ai.service;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class EvaluationQuality {
    public record Retrieval(Double recall, Double precision, Double mrr, int relevant, int returned) { }

    public static Retrieval retrieval(Set<String> gold, List<String> ranked, int depth) {
        if (depth < 1 || depth > 100) throw new IllegalArgumentException("Invalid K");
        if (gold == null || gold.isEmpty()) return new Retrieval(null, null, null, 0, 0);
        List<String> unique = ranked.stream().distinct().limit(depth).toList();
        Set<String> hits = new HashSet<>(unique); hits.retainAll(gold);
        double reciprocal = 0;
        for (int position = 0; position < unique.size(); position++) if (gold.contains(unique.get(position))) { reciprocal = 1.0 / (position + 1); break; }
        return new Retrieval(hits.size() / (double) gold.size(), hits.size() / (double) depth, reciprocal, hits.size(), unique.size());
    }

    private EvaluationQuality() { }
}
