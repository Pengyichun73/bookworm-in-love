package com.peng.tingshu.ai.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

public final class KnowledgeText {
    public static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException failure) {
            throw new IllegalStateException(failure);
        }
    }

    public static String fingerprint(String title, String content, boolean eligible) {
        String body = content == null ? "" : content;
        return hash(title.length() + ":" + title + body.length() + ":" + body + ":" + eligible);
    }

    public static List<String> split(String content) {
        List<String> result = new ArrayList<>();
        if (content == null || content.isBlank()) return result;
        for (String section : content.split("(?m)(?=^#{1,6}\\s)")) {
            String text = section.trim();
            int start = 0;
            while (start < text.length()) {
                int end = Math.min(start + 500, text.length());
                if (end < text.length()) {
                    int boundary = Math.max(text.lastIndexOf('。', end - 1), text.lastIndexOf('\n', end - 1));
                    if (boundary >= start + 250) end = boundary + 1;
                }
                result.add(text.substring(start, end));
                if (end == text.length()) break;
                start = Math.max(start + 1, end - 50);
            }
        }
        return result;
    }

    private KnowledgeText() {
    }

    public static List<String> splitTranscript(String title, String body) {
        List<String> result = new ArrayList<>();
        String[] lines = body.split("\n");
        String prefix = title + "\n" + (lines.length == 0 ? "" : lines[0]) + "\n";
        StringBuilder chunk = new StringBuilder(prefix);
        for (int index = 1; index < lines.length; index++) {
            if (chunk.length() > prefix.length() && chunk.length() + lines[index].length() > 700) {
                result.add(chunk.toString());
                chunk = new StringBuilder(prefix);
            }
            chunk.append(lines[index]).append('\n');
        }
        if (chunk.length() > prefix.length()) result.add(chunk.toString());
        return result;
    }
}
