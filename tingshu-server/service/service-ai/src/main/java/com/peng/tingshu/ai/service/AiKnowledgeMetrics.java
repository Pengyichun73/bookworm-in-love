package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.config.KnowledgeSyncProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@Service
public class AiKnowledgeMetrics {
    private static final com.fasterxml.jackson.databind.ObjectMapper AUDIT_JSON = new com.fasterxml.jackson.databind.ObjectMapper();
    private final JdbcTemplate jdbc;
    private final KnowledgeSyncProperties prices;
    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.beans.factory.ObjectProvider<RemoteRerankGate> remoteRerank;
    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.beans.factory.ObjectProvider<PublicReadSingleflight> publicReads;
    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.beans.factory.ObjectProvider<RetrievalDagExecutor> retrievalDag;
    private final ThreadLocal<Usage> request = new ThreadLocal<>();
    private final java.util.concurrent.atomic.AtomicLong droppedSamples = new java.util.concurrent.atomic.AtomicLong();
    private final java.util.concurrent.ThreadPoolExecutor writer = new java.util.concurrent.ThreadPoolExecutor(1, 1, 0,
            java.util.concurrent.TimeUnit.MILLISECONDS, new java.util.concurrent.ArrayBlockingQueue<>(2048), task -> {
                Thread thread = new Thread(task, "ai-metric-writer");
                thread.setDaemon(true);
                return thread;
            });

    public AiKnowledgeMetrics(JdbcTemplate jdbc, KnowledgeSyncProperties prices) {
        this.jdbc = jdbc;
        this.prices = prices;
    }

    public void add(String metric, double amount) {
        persist(() -> jdbc.update("INSERT INTO ai_kb_metric_daily(metric_day,metric_name,metric_value) VALUES (CURRENT_DATE,?,?) ON DUPLICATE KEY UPDATE metric_value=metric_value+VALUES(metric_value)", metric, amount));
    }

    public void beginRequest() {
        request.set(new Usage());
    }

    public UsageContext captureRequestContext() {
        return new UsageContext(request.get());
    }

    public UsageScope useRequestContext(UsageContext context) {
        Usage previous = request.get();
        if (context.usage == null) request.remove();
        else request.set(context.usage);
        return () -> {
            if (previous == null) request.remove();
            else request.set(previous);
        };
    }

    public Map<String, Object> endRequest() {
        Usage usage = request.get();
        request.remove();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("providerCalls", usage == null ? 0 : usage.snapshot().calls);
        result.put("reportedTokens", usage == null ? 0 : usage.snapshot().tokens);
        result.put("usageComplete", usage != null && usage.snapshot().complete);
        result.put("estimatedCost", usage != null && usage.snapshot().complete && usage.snapshot().costComplete ? usage.snapshot().cost : null);
        return result;
    }

    public void attempted(String operation) {
        AiExecution execution = AiExecution.current();
        if (execution != null) execution.providerCall();
        add(operation + ".calls", 1);
        Usage usage = request.get();
        if (usage != null) usage.addCall();
    }

    public void usage(String operation, Long inputTokens, Long outputTokens) {
        Usage usage = request.get();
        if (inputTokens == null) {
            add(operation + ".usage_unknown", 1);
            if (usage != null) usage.markIncomplete(true);
            return;
        }
        long output = outputTokens == null ? 0 : outputTokens;
        add(operation + ".tokens", inputTokens + output);
        BigDecimal inputPrice = switch (operation) {
            case "embedding" -> prices.getEmbeddingPricePerMillion();
            case "rerank" -> prices.getRerankPricePerMillion();
            default -> prices.getChatInputPricePerMillion();
        };
        BigDecimal outputPrice = "chat".equals(operation) ? prices.getChatOutputPricePerMillion() : BigDecimal.ZERO;
        if (usage != null) usage.addTokens(inputTokens + output);
        if (inputPrice == null || outputPrice == null || ("chat".equals(operation) && outputTokens == null)) {
            add(operation + ".cost_unknown", 1);
            if (usage != null) usage.markIncomplete("chat".equals(operation) && outputTokens == null);
            return;
        }
        BigDecimal cost = inputPrice.multiply(BigDecimal.valueOf(inputTokens)).add(outputPrice.multiply(BigDecimal.valueOf(output)))
                .divide(BigDecimal.valueOf(1_000_000), 8, RoundingMode.HALF_UP);
        add(operation + ".estimated_cost", cost.doubleValue());
        if (usage != null) usage.addCost(cost);
    }

    public Map<String, Object> snapshot() {
        Map<String, Object> result = new LinkedHashMap<>();
        if (remoteRerank != null && remoteRerank.getIfAvailable() != null) result.put("remoteRerankControl", remoteRerank.getObject().snapshot());
        if (publicReads != null && publicReads.getIfAvailable() != null) result.put("publicReadControl", publicReads.getObject().snapshot());
        if (retrievalDag != null && retrievalDag.getIfAvailable() != null) result.put("retrievalDagControl", retrievalDag.getObject().snapshot());
        result.put("droppedMetricSamples", droppedSamples.get());
        result.put("pendingMetricSamples", writer.getQueue().size());
        result.put("daily", jdbc.queryForList("SELECT * FROM ai_kb_metric_daily ORDER BY metric_day DESC,metric_name LIMIT 500"));
        result.put("queue", jdbc.queryForList("SELECT state,COUNT(*) AS jobs,MAX(TIMESTAMPDIFF(SECOND,create_time,CURRENT_TIMESTAMP)) AS oldestAgeSeconds FROM ai_kb_revision GROUP BY state"));
        result.put("cleanup", jdbc.queryForList("SELECT cleanup_state,COUNT(*) AS revisions FROM ai_kb_revision WHERE state IN ('retired','withdrawn') GROUP BY cleanup_state"));
        result.put("lag", jdbc.queryForList("SELECT source_kind,COUNT(*) AS sources,MAX(TIMESTAMPDIFF(SECOND,source_time,CURRENT_TIMESTAMP)) AS maxPendingLagSeconds FROM ai_kb_source_state WHERE NOT (active_revision<=>desired_revision) AND withdrawn=0 GROUP BY source_kind"));
        result.put("recentFailures", jdbc.queryForList("SELECT id,source_kind,source_id,state,attempts,last_error,cleanup_state,cleanup_attempts FROM ai_kb_revision WHERE state='dead' OR cleanup_state='dead' ORDER BY id DESC LIMIT 50"));
        result.put("legacyCleanup", jdbc.queryForList("SELECT legacy_cleanup_state,COUNT(*) AS documents FROM ai_kb_source_state WHERE source_kind='faq' GROUP BY legacy_cleanup_state"));
        result.put("answers", jdbc.queryForList("SELECT COUNT(*) AS requests,SUM(retrieval_mode IN ('keyword','vector','hybrid','transcript-excerpt')) AS retrievalRequests,SUM(retrieval_mode IN ('keyword','vector','hybrid','transcript-excerpt') AND citation_count>0) AS retrievalHitRequests,AVG(duration_ms) AS avgLatencyMs,AVG(IF(usage_complete=1,reported_tokens,NULL)) AS avgReportedTokens,SUM(usage_complete=0) AS unknownUsageRequests,AVG(estimated_cost) AS avgKnownEstimatedCost,SUM(estimated_cost IS NULL) AS unknownCostRequests FROM ai_kb_request_metric WHERE create_time>=CURRENT_DATE"));
        result.put("answerLatency", jdbc.queryForList("WITH samples AS (SELECT duration_ms,ROW_NUMBER() OVER(ORDER BY duration_ms) AS pos,COUNT(*) OVER() AS total FROM ai_kb_request_metric WHERE create_time>=CURRENT_DATE) SELECT MAX(IF(pos=CEIL(total*0.5),duration_ms,NULL)) AS p50Ms,MAX(IF(pos=CEIL(total*0.95),duration_ms,NULL)) AS p95Ms FROM samples"));
        result.put("syncLatency", jdbc.queryForList("WITH samples AS (SELECT sync_lag_ms,ROW_NUMBER() OVER(ORDER BY sync_lag_ms) AS pos,COUNT(*) OVER() AS total FROM ai_kb_revision WHERE activated_at>=CURRENT_DATE AND sync_lag_ms IS NOT NULL AND initial_load=0) SELECT MAX(IF(pos=CEIL(total*0.5),sync_lag_ms,NULL)) AS p50Ms,MAX(IF(pos=CEIL(total*0.95),sync_lag_ms,NULL)) AS p95Ms FROM samples"));
        result.put("backfill", jdbc.queryForList("SELECT COUNT(*) AS revisions,AVG(ready_duration_ms) AS avgEnqueueToReadyMs FROM ai_kb_revision WHERE activated_at>=CURRENT_DATE AND initial_load=1"));
        result.put("note", "金额仅在配置模型单价且提供商返回token用量时估算；检索命中不等于答案准确率，金标指标仍由评估接口产生。");
        return result;
    }

    public void saveRequest(com.peng.tingshu.ai.vo.ChatResponse response, long elapsedMs, Map<String, Object> usage) {
        saveRequest(response, elapsedMs, usage, null);
    }

    public void saveRequest(com.peng.tingshu.ai.vo.ChatResponse response, long elapsedMs, Map<String, Object> usage, String terminalStatus) {
        int citations = response == null || response.getCitations() == null ? 0 : response.getCitations().size();
        String traceId = com.peng.tingshu.common.trace.TraceContext.currentId();
        String mode = "cancelled".equals(terminalStatus) ? "cancelled" : response == null ? "error" : response.getRetrievalMode();
        AiExecution execution = AiExecution.current();
        var routes = execution == null ? java.util.List.<String>of() : execution.routes();
        String routeCode = routes.size() > 1 ? "multi" : routes.isEmpty() ? routeCode(response) : routes.getFirst();
        String outcomeCode = "cancelled".equals(terminalStatus) ? "cancelled" : response == null ? "error" : response.getQueryStatus();
        Map<String, Object> stages = new LinkedHashMap<>();
        stages.put("routes", routes);
        stages.put("retrievals", execution == null ? java.util.List.of() : execution.retrievals());
        stages.put("retrievalMode", mode);
        stages.put("hydeUsed", response != null && response.isHydeUsed());
        stages.put("toolsUsed", response == null ? java.util.List.of() : response.getToolsUsed());
        stages.put("citationCount", citations);
        String evidenceVersion = evidenceVersion(response);
        if ("cancelled".equals(terminalStatus)) add("chat.cancelled", 1);
        persist(() -> {
            try {
                jdbc.update("INSERT INTO ai_kb_request_metric(trace_id,duration_ms,retrieval_mode,citation_count,provider_calls,reported_tokens,usage_complete,estimated_cost,route_code,outcome_code,stage_json,evidence_version) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                        traceId, elapsedMs, mode, citations, usage.get("providerCalls"), usage.get("reportedTokens"), usage.get("usageComplete"), usage.get("estimatedCost"),
                        routeCode, outcomeCode, AUDIT_JSON.writeValueAsString(stages), evidenceVersion);
            } catch (com.fasterxml.jackson.core.JsonProcessingException failure) {
                throw new IllegalStateException("Unable to serialize retrieval audit", failure);
            } catch (org.springframework.jdbc.BadSqlGrammarException migrationNotApplied) {
                if (migrationNotApplied.getSQLException().getErrorCode() != 1054) throw migrationNotApplied;
                jdbc.update("INSERT INTO ai_kb_request_metric(trace_id,duration_ms,retrieval_mode,citation_count,provider_calls,reported_tokens,usage_complete,estimated_cost) VALUES (?,?,?,?,?,?,?,?)",
                        traceId, elapsedMs, mode, citations, usage.get("providerCalls"), usage.get("reportedTokens"), usage.get("usageComplete"), usage.get("estimatedCost"));
                log.info("AI审计字段尚未迁移，已使用兼容指标写入 traceId={}", traceId);
            }
        });
    }

    private String routeCode(com.peng.tingshu.ai.vo.ChatResponse response) {
        if (response == null) return "unknown";
        if (response.getToolsUsed() != null && !response.getToolsUsed().isEmpty()) return response.getToolsUsed().getFirst();
        return response.getAnswerMode() == null ? "unclassified" : response.getAnswerMode();
    }

    private String evidenceVersion(com.peng.tingshu.ai.vo.ChatResponse response) {
        if (response == null || response.getCitations() == null) return "";
        var versions = new java.util.LinkedHashSet<String>();
        int length = 0;
        for (var item : response.getCitations()) {
            if (item == null || item.getRevisionId() == null || item.getSourceKind() == null || item.getSourceId() == null) continue;
            String version = item.getSourceKind() + ":" + item.getSourceId() + ":" + item.getRevisionId();
            if (versions.contains(version)) continue;
            if (length + version.length() > 2048) break;
            versions.add(version);
            length += version.length() + 1;
        }
        return String.join(",", versions);
    }

    private void persist(Runnable operation) {
        try {
            writer.execute(com.peng.tingshu.common.trace.TraceContext.wrap(() -> {
                try {
                    operation.run();
                } catch (Exception failure) {
                    droppedSamples.incrementAndGet();
                    log.debug("AI指标留档暂不可用");
                }
            }));
        } catch (java.util.concurrent.RejectedExecutionException failure) {
            long dropped = droppedSamples.incrementAndGet();
            if (dropped == 1 || dropped % 100 == 0) log.warn("AI指标缓冲已满，累计丢失样本={}", dropped);
        }
    }

    @jakarta.annotation.PreDestroy
    public void close() {
        writer.shutdown();
        try {
            if (!writer.awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS)) writer.shutdownNow();
        } catch (InterruptedException failure) {
            writer.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    public static final class UsageContext {
        private final Usage usage;
        private UsageContext(Usage usage) { this.usage = usage; }
    }

    @FunctionalInterface
    public interface UsageScope extends AutoCloseable {
        @Override
        void close();
    }

    private static class Usage {
        long calls;
        long tokens;
        boolean complete = true;
        boolean costComplete = true;
        BigDecimal cost = BigDecimal.ZERO;

        synchronized void addCall() { calls++; }
        synchronized void addTokens(long value) { tokens += value; }
        synchronized void addCost(BigDecimal value) { cost = cost.add(value); }
        synchronized void markIncomplete(boolean requestIncomplete) {
            costComplete = false;
            if (requestIncomplete) complete = false;
        }
        synchronized UsageSnapshot snapshot() { return new UsageSnapshot(calls, tokens, complete, costComplete, cost); }
    }

    private record UsageSnapshot(long calls, long tokens, boolean complete, boolean costComplete, BigDecimal cost) { }
}
