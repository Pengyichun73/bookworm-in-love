package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.client.LocalEmbeddingClient;
import com.peng.tingshu.ai.config.KnowledgeRetrievalProperties;
import com.peng.tingshu.ai.config.AiProperties;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class KnowledgeChunker {
    private final KnowledgeRetrievalProperties config;
    private final LocalEmbeddingClient local;
    private final AiProperties ai;

    public KnowledgeChunker(KnowledgeRetrievalProperties config, LocalEmbeddingClient local, AiProperties ai) {
        this.config = config;
        this.local = local;
        this.ai = ai;
    }

    public String strategy() {
        var settings = config.getChunking();
        return settings.isEnabled() ? "bge-offset-v1:" + ai.getEmbedding().getLocalModel() + ":" + settings.getMaxTokens() + ":" + settings.getOverlapTokens() : "";
    }

    public boolean tokenizerAvailable() {
        return local.isConfigured();
    }

    public List<String> split(String kind, String title, String body) {
        var settings = config.getChunking();
        if (!settings.isEnabled()) return "transcript".equals(kind)
                ? KnowledgeText.splitTranscript(title, body) : KnowledgeText.split(title + "\n" + body);
        String prefix = title + "\n";
        if ("transcript".equals(kind) && body.contains("\n")) {
            int header = body.indexOf('\n');
            prefix += body.substring(0, header) + "\n";
            body = body.substring(header + 1);
        }
        if (prefix.length() > 2000) throw new IllegalArgumentException("Knowledge prefix too large");
        List<String> chunks = new ArrayList<>();
        for (int start = 0; start < body.length();) {
            int end = Math.min(body.length(), start + 12000);
            if (end < body.length()) {
                int newline = body.lastIndexOf('\n', end - 1);
                if (newline > start) end = newline + 1;
                else if ("transcript".equals(kind)) throw new IllegalArgumentException("Transcript line too large for tokenizer request");
                if (Character.isHighSurrogate(body.charAt(end - 1))) end--;
            }
            String segment = body.substring(start, end);
            if (!segment.isBlank()) chunks.addAll(local.splitTokens(prefix, segment, settings.getMaxTokens(), settings.getOverlapTokens(), "transcript".equals(kind)));
            start = end;
        }
        if (chunks.isEmpty()) chunks.addAll(local.splitTokens("", title, settings.getMaxTokens(), settings.getOverlapTokens(), false));
        return chunks;
    }

    public boolean fitsTokenBudget(String text, int maxTokens) {
        if (text == null || text.isBlank() || !local.isConfigured()) return false;
        return local.countTokens(text) <= maxTokens;
    }

    public int countTokens(String text) {
        return local.countTokens(text);
    }
}
