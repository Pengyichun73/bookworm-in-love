package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.client.SiliconFlowClient.ChunkCandidate;
import java.text.Normalizer;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

final class SongCandidateEvidence {
    private static final Pattern IDENTIFIER = Pattern.compile("[a-z]*[0-9]+[a-z0-9]*");

    private SongCandidateEvidence() { }

    static List<ChunkCandidate> tracks(String term, List<ChunkCandidate> branch) {
        return branch.stream().filter(candidate -> "track".equals(candidate.getSourceKind())
                && candidate.getSourceId() != null && candidate.getSourceId() > 0
                && candidate.getContent() != null && !candidate.getContent().isBlank()
                && matches(term, candidate.getTitle())).toList();
    }

    static boolean matches(String term, String title) {
        if (term == null || title == null) return false;
        String expected = normalize(term);
        // 不把标题末尾的编号与分隔符后的拉丁字母署名连成一个标识。
        String actual = normalize(term.contains(" — ") ? title : title.split(" — ", 2)[0]);
        if (expected.length() < 2 || actual.isEmpty()) return false;
        // 含编号的候选必须命中完整编号，防止把第 2 集误认为第 20 集。
        var identifiers = IDENTIFIER.matcher(expected);
        if (identifiers.find()) {
            Set<String> found = new HashSet<>();
            var tokens = IDENTIFIER.matcher(actual);
            while (tokens.find()) found.add(tokens.group());
            do {
                if (!found.contains(identifiers.group())) return false;
            } while (identifiers.find());
        }
        if (actual.contains(expected)) return true;
        if (expected.length() < 3) return false;
        Set<String> expectedPairs = pairs(expected);
        Set<String> actualPairs = pairs(actual);
        long overlap = expectedPairs.stream().filter(actualPairs::contains).count();
        return overlap >= 2 && (double) overlap / expectedPairs.size() >= 0.6;
    }

    private static Set<String> pairs(String value) {
        int[] points = value.codePoints().toArray();
        Set<String> pairs = new HashSet<>();
        for (int index = 0; index + 1 < points.length; index++) pairs.add(new String(points, index, 2));
        return pairs;
    }

    private static String normalize(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replaceAll("[\\p{P}\\p{Z}\\s]", "");
    }
}
