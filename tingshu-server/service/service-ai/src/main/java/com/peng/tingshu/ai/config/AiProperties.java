package com.peng.tingshu.ai.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

@Data
@Configuration
@ConfigurationProperties(prefix = "ai")
public class AiProperties {

    private Chat chat = new Chat();
    private Embedding embedding = new Embedding();
    private Rerank rerank = new Rerank();
    private Qdrant qdrant = new Qdrant();
    private Retrieval retrieval = new Retrieval();
    private ChatLimit chatLimit = new ChatLimit();

    public boolean isChatConfigured() {
        return StringUtils.hasText(chat.getBaseUrl()) && StringUtils.hasText(chat.getModel());
    }

    public boolean isEmbeddingConfigured() {
        return StringUtils.hasText(embedding.getBaseUrl())
                && StringUtils.hasText(embedding.getModel())
                && StringUtils.hasText(embedding.getApiKey());
    }

    public boolean isLocalEmbeddingConfigured() {
        return StringUtils.hasText(embedding.getLocalBaseUrl())
                && StringUtils.hasText(embedding.getLocalModel())
                && embedding.isLocalEnabled()
                && "BAAI/bge-large-zh-v1.5".equals(embedding.getLocalModel())
                && Integer.valueOf(1024).equals(embedding.getDimensions())
                && StringUtils.hasText(embedding.getLocalCollection())
                && !embedding.getLocalCollection().equals(qdrant.getCollection());
    }

    public boolean isRerankConfigured() {
        return StringUtils.hasText(rerank.getBaseUrl())
                && StringUtils.hasText(rerank.getModel())
                && StringUtils.hasText(rerank.getApiKey());
    }

    @Data
    public static class Chat {
        private String baseUrl;
        private String model;
        private String apiKey;
        private Integer timeoutSeconds = 30;
        private Integer maxTokens = 800;
        private Integer streamMaxTokens = 4096;
        private Integer streamTimeoutSeconds = 60;
    }

    @Data
    public static class Embedding {
        private String baseUrl;
        private String model;
        private String apiKey;
        private String localBaseUrl;
        private String localModel;
        private String localApiKey;
        private boolean localEnabled = false;
        private boolean localOnly = false;
        private String localCollection = "bookworm_bge_large_zh_v15";
        private Integer localThreshold = 300;
        private Integer dimensions = 1024;
        private Integer batchSize = 16;
        private Integer timeoutSeconds = 20;
    }

    @Data
    public static class Rerank {
        private String baseUrl;
        private String model;
        private String apiKey;
        private Integer topN = 8;
        private Integer timeoutSeconds = 15;
    }

    @Data
    public static class Qdrant {
        private String apiKey;
        private String baseUrl;
        private String collection = "bookworm_faq";
        private Integer vectorSize = 1024;
        private Integer timeoutSeconds = 10;
    }

    @Data
    public static class Retrieval {
        private Integer candidateK = 16;
        private Integer finalTopK = 4;
        private Double minScore = 0.35;
        private Integer minDocs = 2;
        private Double gapAbs = 0.5;
        private Double gapRatio = 0.25;
        private Integer hydeMaxCalls = 1;
    }

    @Data
    public static class ChatLimit {
        private Integer userPerHour = 60;
        private Integer ipPerHour = 200;
    }
}
