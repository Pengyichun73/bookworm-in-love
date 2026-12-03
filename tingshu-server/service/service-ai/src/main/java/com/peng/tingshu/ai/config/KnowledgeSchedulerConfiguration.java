package com.peng.tingshu.ai.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration
@ConditionalOnProperty(prefix = "ai.ingestion", name = "enabled", havingValue = "true")
public class KnowledgeSchedulerConfiguration {
    @Bean
    public ThreadPoolTaskScheduler knowledgeTaskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(2);
        scheduler.setThreadNamePrefix("knowledge-sync-");
        scheduler.setRemoveOnCancelPolicy(true);
        return scheduler;
    }
}
