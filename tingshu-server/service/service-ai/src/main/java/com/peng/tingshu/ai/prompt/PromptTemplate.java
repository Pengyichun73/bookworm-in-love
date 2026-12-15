package com.peng.tingshu.ai.prompt;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

public enum PromptTemplate {
    CHAT_SYSTEM("chat/system"),
    CHAT_USER("chat/user", "history", "knowledge", "business", "question"),
    CHAT_HISTORY("chat/history", "turns"),
    CHAT_TURN("chat/turn", "question", "answer"),
    INTENT_SYSTEM("intent/system"),
    INTENT_USER("intent/user", "question", "hasTrack", "hasCreator", "candidates"),
    CLASSIFIER_SYSTEM("intent/classifier"),
    AUDIO_SYSTEM("audio/system", "scope"),
    AUDIO_USER("audio/user", "action", "task", "evidence"),
    AUDIO_SCOPE_PUBLISHED("audio/scope-published"),
    AUDIO_SCOPE_CUTOFF("audio/scope-cutoff", "cutoff"),
    AUDIO_OVERVIEW("audio/overview"),
    AUDIO_HIGHLIGHTS("audio/highlights"),
    AUDIO_QUESTION("audio/question"),
    AUDIO_VERIFY_SYSTEM("audio/verify-system"),
    AUDIO_VERIFY_USER("audio/verify-user", "claims"),
    HYDE_SYSTEM("retrieval/hyde-system"),
    HYDE_USER("retrieval/hyde-user", "question"),
    EMBEDDING_QUERY("retrieval/embedding-query", "question"),
    KNOWLEDGE_EVIDENCE("knowledge/evidence", "kind", "sourceId", "chunkId", "scope", "title", "content"),
    KNOWLEDGE_FAQ_SCOPE("knowledge/faq-scope"),
    KNOWLEDGE_ALBUM_SCOPE("knowledge/album-scope"),
    KNOWLEDGE_TRANSCRIPT_SCOPE("knowledge/transcript-scope"),
    KNOWLEDGE_UNKNOWN_SCOPE("knowledge/unknown-scope");

    private static final Pattern SLOT = Pattern.compile("\\{\\{([A-Za-z][A-Za-z0-9]*)}}");
    private static final Map<PromptTemplate, String> CACHE = new ConcurrentHashMap<>();
    private final String resource;
    private final Set<String> parameters;

    PromptTemplate(String resource, String... parameters) {
        this.resource = "/prompts/" + resource + ".txt";
        this.parameters = Set.of(parameters);
    }

    public String text() {
        return render(Map.of());
    }

    public static String fingerprint(PromptTemplate... templates) {
        try {
            var digest = java.security.MessageDigest.getInstance("SHA-256");
            for (PromptTemplate template : templates) {
                digest.update(template.name().getBytes(StandardCharsets.UTF_8));
                digest.update((byte) 0);
                digest.update(CACHE.computeIfAbsent(template, PromptTemplate::load).getBytes(StandardCharsets.UTF_8));
                digest.update((byte) 0);
            }
            return java.util.HexFormat.of().formatHex(digest.digest());
        } catch (java.security.NoSuchAlgorithmException failure) {
            throw new IllegalStateException("SHA-256 unavailable", failure);
        }
    }

    public String render(Map<String, String> values) {
        if (!parameters.equals(values.keySet()) || values.values().stream().anyMatch(value -> value == null)) {
            throw new IllegalArgumentException("Prompt parameters do not match: " + name());
        }
        String template = CACHE.computeIfAbsent(this, PromptTemplate::load);
        var matcher = SLOT.matcher(template);
        StringBuilder rendered = new StringBuilder();
        while (matcher.find()) {
            matcher.appendReplacement(rendered, java.util.regex.Matcher.quoteReplacement(values.get(matcher.group(1))));
        }
        matcher.appendTail(rendered);
        return rendered.toString();
    }

    private String load() {
        try (var stream = PromptTemplate.class.getResourceAsStream(resource)) {
            if (stream == null) throw new IllegalStateException("Missing prompt resource: " + resource);
            String template = new String(stream.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n").stripTrailing();
            if (template.isBlank()) throw new IllegalStateException("Empty prompt resource: " + resource);
            Set<String> slots = new java.util.HashSet<>();
            SLOT.matcher(template).results().forEach(match -> slots.add(match.group(1)));
            if (!parameters.equals(slots)) throw new IllegalStateException("Prompt slots do not match registry: " + resource);
            return template;
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot load prompt resource: " + resource, failure);
        }
    }
}
