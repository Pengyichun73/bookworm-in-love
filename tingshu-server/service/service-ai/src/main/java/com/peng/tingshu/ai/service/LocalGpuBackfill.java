package com.peng.tingshu.ai.service;

import com.alibaba.fastjson.JSON;
import com.peng.tingshu.ai.config.AiProperties;
import com.peng.tingshu.ai.config.KnowledgeSyncProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@ConditionalOnProperty(name = "ai.ingestion.local-batch-enabled", havingValue = "true")
public class LocalGpuBackfill {
    private final KnowledgeIndexWorker worker;
    private final KnowledgeScanService scanner;
    private final KnowledgeSyncStore store;
    private final boolean classifiedRetries;
    private final String sourceKind;
    private final java.util.List<String> sourceKinds;
    private long completed;
    private int idleScans;
    private volatile boolean finished;
    private volatile boolean scanComplete;
    private long nextRunAt;
    private long totalChunks;
    private final long startedAt = System.currentTimeMillis();

    public LocalGpuBackfill(KnowledgeIndexWorker worker, KnowledgeScanService scanner,
                            KnowledgeSyncStore store, AiProperties ai, KnowledgeSyncProperties config) {
        if (!ai.getEmbedding().isLocalOnly() || !ai.isLocalEmbeddingConfigured()
                || config.isEnabled() || config.isEventsEnabled()) {
            throw new IllegalStateException("GPU backfill requires local-only mode and disabled competing ingestion");
        }
        this.worker = worker;
        this.scanner = scanner;
        this.store = store;
        this.classifiedRetries = config.getRetry().isEnabled();
        this.sourceKind = "all".equals(config.getLocalBatchSourceKind()) ? null : config.getLocalBatchSourceKind();
        this.sourceKinds = sourceKind == null ? java.util.List.of("faq", "album", "track", "transcript") : java.util.List.of(sourceKind);
        writeStatus("starting");
    }

    @Scheduled(fixedDelay = 100)
    public void runBatch() {
        if (finished || System.currentTimeMillis() < nextRunAt) return;
        long batchStarted = System.currentTimeMillis();
        try {
            var receipts = worker.processLocalBatch(sourceKind);
            if (!receipts.isEmpty()) {
                idleScans = 0;
                long batchChunks = 0;
                for (var receipt : receipts) {
                    if ("active".equals(receipt.get("state")) && ((Number) receipt.get("chunks")).intValue() > 0) {
                        completed++;
                        batchChunks += ((Number) receipt.get("chunks")).longValue();
                        if (completed <= 10) {
                            log.info("GPU_BACKFILL_SUCCESS count={} receipt={}", completed, JSON.toJSONString(receipt));
                        }
                    }
                }
                totalChunks += batchChunks;
                log.info("GPU_BACKFILL_BATCH completed={} chunks={} batchSources={} batchChunks={} durationMs={}",
                        completed, totalChunks, receipts.size(), batchChunks, System.currentTimeMillis() - batchStarted);
                writeStatus("running");
            } else {
                nextRunAt = System.currentTimeMillis() + 2000;
                writeStatus(scanComplete ? "running" : "scanning");
                if (!scanComplete) return;
                Long outstanding = store.jdbc().queryForObject("SELECT COUNT(*) FROM ai_kb_revision r JOIN ai_kb_source_state s ON s.desired_revision=r.id WHERE r.state IN ('pending','working') AND (? IS NULL OR r.source_kind=?)", Long.class, sourceKind, sourceKind);
                Long cursors = store.jdbc().queryForObject("SELECT COUNT(*) FROM ai_kb_scan_cursor WHERE source_kind IN ('faq','album','track','transcript') AND upper_time IS NOT NULL AND (? IS NULL OR source_kind=?)", Long.class, sourceKind, sourceKind);
                if (Long.valueOf(0).equals(outstanding) && Long.valueOf(0).equals(cursors)) idleScans++;
                else idleScans = 0;
                if (idleScans >= 2) {
                    Long dead = store.jdbc().queryForObject("SELECT COUNT(*) FROM ai_kb_revision r JOIN ai_kb_source_state s ON s.desired_revision=r.id WHERE r.state='dead' AND (? IS NULL OR r.source_kind=?)", Long.class, sourceKind, sourceKind);
                    finished = true;
                    log.info("GPU_BACKFILL_FINISHED completed={} dead={}", completed, dead);
                    writeStatus(dead != null && dead > 0 ? "finished_with_failures" : "finished");
                }
            }
        } catch (Exception failure) {
            if (classifiedRetries) log.warn("GPU_BACKFILL_BATCH_FAILED reason={}", KnowledgeFailurePolicy.classify(failure).code());
            else log.warn("GPU_BACKFILL_RETRY reason={}", failure.getClass().getSimpleName(), failure);
            nextRunAt = System.currentTimeMillis() + 10000;
            writeStatus("retrying");
        }
    }

    private void writeStatus(String state) {
        try {
            var counts = store.jdbc().queryForList("SELECT r.source_kind,r.state,COUNT(*) AS count FROM ai_kb_revision r JOIN ai_kb_source_state s ON s.desired_revision=r.id GROUP BY r.source_kind,r.state");
            var snapshot = new java.util.LinkedHashMap<String, Object>(java.util.Map.of("state", state, "completedThisRun", completed, "chunksThisRun", totalChunks,
                    "elapsedMs", System.currentTimeMillis() - startedAt, "updatedAt", java.time.Instant.now().toString(),
                    "localOnly", true, "batchSources", 16, "chunkBatch", 32, "counts", counts));
            snapshot.put("sourceKind", sourceKind == null ? "all" : sourceKind);
            snapshot.put("scanComplete", scanComplete);
            var path = java.nio.file.Path.of("/app/logs/service-ai/gpu-backfill-status.json");
            var temporary = path.resolveSibling("gpu-backfill-status.tmp");
            java.nio.file.Files.writeString(temporary, JSON.toJSONString(snapshot));
            java.nio.file.Files.move(temporary, path, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception failure) {
            log.warn("GPU_BACKFILL_STATUS_UNAVAILABLE reason={}", failure.getClass().getSimpleName());
        }
    }

    @Scheduled(fixedDelay = 1000)
    public void scanNextPage() {
        if (finished || scanComplete) return;
        try {
            for (String kind : sourceKinds) scanner.scan(kind, 1);
            Long cursors = store.jdbc().queryForObject("SELECT COUNT(*) FROM ai_kb_scan_cursor WHERE source_kind IN ('faq','album','track','transcript') AND (upper_time IS NOT NULL OR lease_until>CURRENT_TIMESTAMP(6)) AND (? IS NULL OR source_kind=?)", Long.class, sourceKind, sourceKind);
            if (Long.valueOf(0).equals(cursors)) {
                scanComplete = true;
                log.info("GPU_BACKFILL_SCAN_COMPLETE");
            }
        } catch (Exception failure) {
            log.warn("GPU_BACKFILL_SCAN_RETRY reason={}", failure.getClass().getSimpleName());
        }
    }
}
