package com.peng.tingshu.ai.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.validation.annotation.Validated;

@Data
@Configuration
@ConfigurationProperties(prefix = "ai.runtime")
@Validated
public class AiRuntimeProperties {
    @Min(1)
    @Max(32)
    private int maxActiveRequests = 4;
    @Min(5)
    @Max(120)
    private int requestTimeoutSeconds = 110;
    private boolean retrievalDagEnabled = false;
    @Min(1)
    @Max(32)
    private int retrievalDagQueueCapacity = 8;
    @jakarta.validation.Valid
    private PublicReads publicReads = new PublicReads();
    @jakarta.validation.Valid
    private RemoteRerank remoteRerank = new RemoteRerank();

    @Data
    public static class PublicReads {
        private boolean singleflightEnabled = false;
        @Min(1) @Max(32)
        private int maxKeys = 8;
        @Min(1) @Max(128)
        private int maxSubscribers = 32;
        @Min(100) @Max(15000)
        private int waitTimeoutMs = 5000;
    }

    @Data
    public static class RemoteRerank {
        private boolean adaptiveEnabled = false;
        @Min(1) @Max(2)
        private int minConcurrency = 1;
        @Min(1) @Max(2)
        private int maxConcurrency = 2;
        @Min(10) @Max(1000)
        private int minSamples = 20;
        @Min(100) @Max(30000)
        private int targetLatencyMs = 1500;
        @Min(1000) @Max(60000)
        private int cooldownMs = 10000;
        @Min(5) @Max(300)
        private int sampleWindowSeconds = 30;

        @jakarta.validation.constraints.AssertTrue(message = "Remote rerank concurrency bounds must be ordered")
        public boolean isOrdered() { return minConcurrency <= maxConcurrency; }
    }
}
