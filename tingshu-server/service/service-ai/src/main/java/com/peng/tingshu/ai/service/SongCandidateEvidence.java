package com.peng.tingshu.ai.service;

import java.text.Normalizer;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

final class SongCandidateEvidence {
    private static final Pattern IDENTIFIER = Pattern.compile("[a-z]*[0-9]+[a-z0-9]*");

    private SongCandidateEvidence() { }

    static boolean matches(String term, String title) {
        if (term == null || title == null) return false;
        String expected = normalize(term);
        String actual = normalize(title);
        if (expected.length() < 2 || actual.isEmpty()) return false;
        var identifiers = IDENTIFIER.matcher(expected);
        while (identifiers.find()) {
            if (!actual.contains(identifiers.group())) return false;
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
