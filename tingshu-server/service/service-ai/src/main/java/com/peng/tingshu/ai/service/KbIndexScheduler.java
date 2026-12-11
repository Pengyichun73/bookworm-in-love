package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.config.KnowledgeSyncProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class KbIndexScheduler {
    private final KnowledgeSyncProperties config;
    private final KnowledgeScanService scanner;
    private final KnowledgeIndexWorker worker;

    public KbIndexScheduler(KnowledgeSyncProperties config, KnowledgeScanService scanner, KnowledgeIndexWorker worker) {
        this.config = config;
        this.scanner = scanner;
        this.worker = worker;
    }

    @Scheduled(fixedDelayString = "${ai.ingestion.scan-ms:60000}")
    public void scan() {
        if (!config.isEnabled()) return;
        for (String kind : java.util.List.of("faq", "album", "track", "transcript")) {
            try {
                scanner.scan(kind);
            } catch (Exception failure) {
                log.warn("知识增量扫描未完成，source={}，原因={}", kind, failure.getClass().getSimpleName());
            }
        }
    }

    @Scheduled(fixedDelayString = "${ai.ingestion.worker-ms:5000}")
    public void process() {
        if (!config.isEnabled()) return;
        try {
            worker.process();
            worker.cleanup();
        } catch (Exception failure) {
            log.warn("知识索引任务暂不可用，原因={}", failure.getClass().getSimpleName());
        }
    }

    @Scheduled(fixedDelayString = "${ai.ingestion.reconcile-ms:600000}")
    public void reconcile() {
        if (!config.isEnabled()) return;
        for (String kind : java.util.List.of("faq", "album", "track", "transcript")) {
            try {
                scanner.reconcile(kind);
            } catch (Exception failure) {
                log.warn("知识来源对账未完成，source={}，原因={}", kind, failure.getClass().getSimpleName());
            }
        }
    }
}
