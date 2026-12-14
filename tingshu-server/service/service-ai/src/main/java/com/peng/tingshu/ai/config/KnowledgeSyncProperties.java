package com.peng.tingshu.ai.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.math.BigDecimal;

@Data
@Configuration
@ConfigurationProperties(prefix = "ai.ingestion")
@org.springframework.validation.annotation.Validated
public class KnowledgeSyncProperties {
    private boolean enabled = false;
    private boolean eventsEnabled = false;
    @jakarta.validation.constraints.Pattern(regexp = "all|transcript")
    private String localBatchSourceKind = "all";
    @jakarta.validation.constraints.Min(1)
    @jakarta.validation.constraints.Max(500)
    private int batchSize = 100;
    private int pagesPerRun = 10;
    private int jobsPerRun = 4;
    @jakarta.validation.constraints.Min(1)
    @jakarta.validation.constraints.Max(10)
    private int maxAttempts = 3;
    @jakarta.validation.constraints.Min(60)
    @jakarta.validation.constraints.Max(3600)
    private int leaseSeconds = 180;
    private int lookbackSeconds = 30;
    private BigDecimal embeddingPricePerMillion;
    private BigDecimal rerankPricePerMillion;
    private BigDecimal chatInputPricePerMillion;
    private BigDecimal chatOutputPricePerMillion;
}
