package com.peng.tingshu.ai.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.validation.annotation.Validated;

@Data
@Validated
@Configuration
@ConfigurationProperties(prefix = "ai.knowledge")
public class KnowledgeRetrievalProperties {
    @Valid
    private Bm25 bm25 = new Bm25();
    @Valid
    private Chunking chunking = new Chunking();
    @Valid
    private Diversity diversity = new Diversity();
    @Valid
    private Rrf rrf = new Rrf();
    @Valid
    private WindowExpansion windowExpansion = new WindowExpansion();

    @Data
    public static class Bm25 {
        private boolean enabled = false;
        private boolean projectionEnabled = false;
        private String baseUrl;
        @lombok.ToString.Exclude
        private String apiKey;
        @Pattern(regexp = "bookworm-kb-[a-z0-9-]+")
        private String index = "bookworm-kb-bm25-v1";
        @Min(1) @Max(10)
        private int timeoutSeconds = 3;
        @Min(1) @Max(100)
        private int batchSize = 50;
    }

    @Data
    public static class Chunking {
        private boolean enabled = false;
        @Min(128) @Max(480)
        private int maxTokens = 480;
        @Min(0) @Max(64)
        private int overlapTokens = 48;
    }

    @Data
    public static class Diversity {
        private boolean enabled = false;
        @DecimalMin("0.5") @DecimalMax("1.0")
        private double relevanceWeight = 0.8;
        @Min(1) @Max(20)
        private int maxPerSource = 3;
    }

    @Data
    public static class Rrf {
        @DecimalMin("0.0") @DecimalMax("4.0")
        private double vectorWeight = 1.0;
        @DecimalMin("0.0") @DecimalMax("4.0")
        private double bm25Weight = 1.0;
        @DecimalMin("0.0") @DecimalMax("4.0")
        private double keywordWeight = 1.0;
        @Min(1) @Max(200)
        private int rankConstant = 60;

        @AssertTrue(message = "At least one RRF branch must have a positive finite weight")
        public boolean isWeightConfigurationValid() {
            return Double.isFinite(vectorWeight) && Double.isFinite(bm25Weight) && Double.isFinite(keywordWeight)
                    && vectorWeight + bm25Weight + keywordWeight > 0;
        }
    }

    @Data
    public static class WindowExpansion {
        private boolean enabled = false;
        @Min(512) @Max(32768)
        private int maxTokens = 4096;
        @Min(1) @Max(3)
        private int neighborsPerSide = 1;
        @Min(2) @Max(32)
        private int maxTokenChecks = 12;
    }
}
