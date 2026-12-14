package com.peng.tingshu.ai.service;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

final class LiteralEvidence {
    private static final Pattern QUOTED = Pattern.compile("[“\"「]([^”\"」]{2,180})[”\"」]");
    private static final Pattern INSTRUCTIONS = Pattern.compile("原文问答|当前声音问答|精彩片段|高光片段|当前声音|这段音频|这首歌|当前章节|已审核|已发布|请根据|不要推测|没有写出|未说明|说明|告诉我|能否|是否|有没有|为什么|什么意思|是什么|在哪里|哪里|怎么|歌词|字幕|原句|片段|内容|场景|故事|出现|提到|总结|解释|核对|一下|根据|中的|什么|没有|不是|不要|不能|可以|已经|还是|这个|那个|哪些|是否|以及|相关|请|的|了|吗|呢");
    private static final Pattern WORDS = Pattern.compile("[\\p{IsHan}]{2,}|[\\p{IsHiragana}\\p{IsKatakana}ー]{2,}|[a-z0-9]{2,}");

    private LiteralEvidence() { }

    static List<String> terms(String question) {
        String normalized = normalize(question);
        Set<String> terms = new LinkedHashSet<>();
        var quoted = QUOTED.matcher(normalized);
        while (quoted.find() && terms.size() < 8) terms.add(quoted.group(1));
        if (!terms.isEmpty()) return List.copyOf(terms);
        var words = WORDS.matcher(INSTRUCTIONS.matcher(normalized).replaceAll(" "));
        while (words.find() && terms.size() < 24) {
            String word = words.group();
            if (word.length() <= 4 || !word.matches("[\\p{IsHan}]+")) terms.add(word);
            else {
                terms.add(word);
                for (int index = 0; index < word.length() - 1 && terms.size() < 24; index++) terms.add(word.substring(index, index + 2));
            }
        }
        return new ArrayList<>(terms);
    }

    static int support(String content, List<String> terms) {
        String normalized = normalize(content);
        int longest = terms.stream().filter(normalized::contains).mapToInt(String::length).max().orElse(0);
        long matched = terms.stream().filter(normalized::contains).count();
        return longest >= 3 || matched >= 2 ? longest + (int) matched : 0;
    }

    private static String normalize(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
    }
}
