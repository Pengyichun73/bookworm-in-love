package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.config.AiRuntimeProperties;
import com.peng.tingshu.ai.config.KnowledgeRetrievalProperties;
import com.peng.tingshu.ai.config.KnowledgeSyncProperties;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class KnowledgeMaintenance {
    private final KnowledgeSyncStore store;
    private final KnowledgeScanService scanner;
    private final KnowledgeRetrievalProperties retrieval;
    private final KnowledgeSyncProperties ingestion;
    private final AiRuntimeProperties runtime;
    private final Environment environment;

    public KnowledgeMaintenance(KnowledgeSyncStore store, KnowledgeScanService scanner,
                                KnowledgeRetrievalProperties retrieval, KnowledgeSyncProperties ingestion,
                                AiRuntimeProperties runtime, Environment environment) {
        this.store = store;
        this.scanner = scanner;
        this.retrieval = retrieval;
        this.ingestion = ingestion;
        this.runtime = runtime;
        this.environment = environment;
    }

    public Map<String, Object> configuration() {
        var result = new LinkedHashMap<String, Object>();
        result.put("runtime", Map.of("maxActiveRequests", runtime.getMaxActiveRequests(),
                "requestTimeoutSeconds", runtime.getRequestTimeoutSeconds(),
                "retrievalDagEnabled", runtime.isRetrievalDagEnabled(),
                "retrievalDagQueueCapacity", runtime.getRetrievalDagQueueCapacity(),
                "publicReads", runtime.getPublicReads(), "remoteRerank", runtime.getRemoteRerank()));
        result.put("bm25", Map.of("enabled", retrieval.getBm25().isEnabled(),
                "projectionEnabled", retrieval.getBm25().isProjectionEnabled(), "index", retrieval.getBm25().getIndex(),
                "timeoutSeconds", retrieval.getBm25().getTimeoutSeconds(), "batchSize", retrieval.getBm25().getBatchSize()));
        result.put("diversity", retrieval.getDiversity());
        result.put("rrf", retrieval.getRrf());
        result.put("windowExpansion", retrieval.getWindowExpansion());
        result.put("chunking", retrieval.getChunking());
        result.put("ingestion", Map.of("enabled", ingestion.isEnabled(), "eventsEnabled", ingestion.isEventsEnabled(),
                "localBatchEnabled", environment.getProperty("ai.ingestion.local-batch-enabled", Boolean.class, false),
                "localBatchSourceKind", ingestion.getLocalBatchSourceKind(), "fairSchedulingEnabled", ingestion.isFairSchedulingEnabled(),
                "retry", ingestion.getRetry(), "batchSize", ingestion.getBatchSize(), "pagesPerRun", ingestion.getPagesPerRun(),
                "jobsPerRun", ingestion.getJobsPerRun(), "leaseSeconds", ingestion.getLeaseSeconds()));
        return result;
    }

    public Map<String, Object> status() {
        var result = new LinkedHashMap<String, Object>();
        result.put("checkedAt", java.time.Instant.now().toString());
        result.put("configuration", configuration());
        result.put("cursors", store.jdbc().queryForList("SELECT source_kind,cursor_time,cursor_id,upper_time,lease_until FROM ai_kb_scan_cursor ORDER BY source_kind"));
        result.put("desiredStates", store.jdbc().queryForList("SELECT r.source_kind,r.state,r.withdrawn,COUNT(*) AS revisions,SUM((SELECT COUNT(*) FROM ai_kb_revision_chunk c WHERE c.revision_id=r.id)) AS chunks FROM ai_kb_revision r JOIN ai_kb_source_state s ON s.source_kind=r.source_kind AND s.source_id=r.source_id AND s.desired_revision=r.id GROUP BY r.source_kind,r.state,r.withdrawn"));
        result.put("cleanup", store.jdbc().queryForList("SELECT r.state,r.cleanup_state,COUNT(*) AS revisions FROM ai_kb_revision r WHERE r.state IN ('retired','withdrawn') GROUP BY r.state,r.cleanup_state"));
        return result;
    }

    public Map<String, Object> scan(String kind, int limit) {
        if (!List.of("faq", "album", "track", "transcript").contains(kind) || limit < 1 || limit > 10) {
            throw new IllegalArgumentException("Invalid bounded maintenance scan");
        }
        boolean acquired = scanner.scanBounded(kind, limit);
        return Map.of("sourceKind", kind, "maximumSources", limit, "leaseAcquired", acquired,
                "cursor", store.jdbc().queryForMap("SELECT source_kind,cursor_time,cursor_id,upper_time,lease_until FROM ai_kb_scan_cursor WHERE source_kind=?", kind),
                "note", "只扫描一页并登记变更，不自动执行向量推理；按来源刷新/构建及状态回读维护，未开启全库调度");
    }
}
