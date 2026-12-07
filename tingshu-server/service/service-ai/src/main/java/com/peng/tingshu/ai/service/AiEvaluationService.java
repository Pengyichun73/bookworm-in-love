package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.mapper.AiEvalCaseResultMapper;
import com.peng.tingshu.ai.mapper.AiEvalRunMapper;
import com.peng.tingshu.ai.model.AiEvalCaseResult;
import com.peng.tingshu.ai.model.AiEvalRun;
import com.peng.tingshu.ai.vo.ChatRequest;
import com.peng.tingshu.ai.vo.ChatResponse;
import com.peng.tingshu.common.execption.GuiguException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

@Service
public class AiEvaluationService {
    private final AiChatService chat;
    private final AiEvalRunMapper runs;
    private final AiEvalCaseResultMapper cases;
    private final AiKnowledgeMetrics metrics;
    private final java.util.concurrent.Semaphore active = new java.util.concurrent.Semaphore(1);

    public AiEvaluationService(AiChatService chat, AiEvalRunMapper runs, AiEvalCaseResultMapper cases, AiKnowledgeMetrics metrics) {
        this.chat = chat; this.runs = runs; this.cases = cases; this.metrics = metrics;
    }

    public AiEvalRun run(String datasetVersion, List<EvaluationCase> input) { return run(datasetVersion, input, false); }

    public AiEvalRun run(String datasetVersion, List<EvaluationCase> input, boolean allowModels) {
        return run(datasetVersion, input, allowModels, 6);
    }

    public AiEvalRun run(String datasetVersion, List<EvaluationCase> input, boolean allowModels, int maxProviderCalls) {
        if (maxProviderCalls < 1 || maxProviderCalls > 100) throw new GuiguException(400, "批次提供商总调用预算须为1至100");
        if (datasetVersion == null || !datasetVersion.matches("[a-zA-Z0-9._-]{1,50}") || input == null || input.isEmpty() || input.size() > 100) throw new GuiguException(400, "批次版本或题目数量无效，最多100题");
        Set<String> identities = new HashSet<>();
        for (var item : input) {
            if (item == null || item.caseId == null || !item.caseId.matches("[a-zA-Z0-9._-]{1,64}") || !identities.add(item.caseId)
                    || item.getQuestion() == null || item.getQuestion().isBlank() || item.getQuestion().length() > 500 || item.userId != null) throw new GuiguException(400, "题号重复、问题无效或企图指定私人用户身份");
        }
        if (!active.tryAcquire()) throw new GuiguException(409, "已有评价批次运行，不重复执行");
        try {
            var run = new AiEvalRun();
            run.setDatasetVersion(datasetVersion); run.setCaseCount(input.size()); run.setCreateTime(new Date());
            List<AiEvalCaseResult> results = new ArrayList<>();
            List<Long> elapsed = new ArrayList<>();
            int coverage = 0;
            long tokens = 0;
            boolean complete = true;
            String batch = UUID.randomUUID().toString();
            int remaining = maxProviderCalls;
            for (var item : input) {
                item.setSessionId("eval-" + UUID.randomUUID());
                long start = System.nanoTime();
                ChatResponse response = null;
                String failureText = null;
                metrics.beginRequest();
                AiExecution execution = new AiExecution(null, null, allowModels ? Math.min(6, remaining) : 0);
                AiExecution.install(execution);
                Map<String, Object> usage;
                try {
                    if (allowModels && remaining == 0) failureText = "评价未执行：批次提供商总调用预算已耗尽";
                    else response = chat.chat(item, null, "evaluation:" + batch + ":" + item.caseId);
                }
                catch (RuntimeException failure) { failureText = "评价请求未完成：" + failure.getClass().getSimpleName(); }
                finally { usage = metrics.endRequest(); execution.cancel(); AiExecution.clear(); }
                long duration = (System.nanoTime() - start) / 1_000_000;
                remaining = Math.max(0, remaining - ((Number) usage.get("providerCalls")).intValue());
                elapsed.add(duration);
                tokens += ((Number) usage.get("reportedTokens")).longValue(); complete &= Boolean.TRUE.equals(usage.get("usageComplete"));
                var result = new AiEvalCaseResult();
                result.setCaseId(item.caseId); result.setQuestion(item.getQuestion()); result.setExpectedPoints(item.expectedPoints);
                result.setAnswer(response == null ? failureText : response.getAnswer());
                boolean cited = response != null && !response.getCitations().isEmpty();
                result.setCitationHit(cited); result.setLatencyMs(duration);
                if (cited) coverage++;
                results.add(result);
            }
            run.setCitationHitRate(BigDecimal.valueOf(coverage).divide(BigDecimal.valueOf(input.size()), 4, RoundingMode.HALF_UP));
            elapsed.sort(Long::compareTo);
            run.setP50LatencyMs(elapsed.get((int) Math.ceil(elapsed.size() * .5) - 1));
            run.setP95LatencyMs(elapsed.get((int) Math.ceil(elapsed.size() * .95) - 1));
            run.setAvgTokens(complete ? BigDecimal.valueOf(tokens).divide(BigDecimal.valueOf(input.size()), 2, RoundingMode.HALF_UP) : null);
            runs.insert(run);
            for (var result : results) { result.setRunId(run.getId()); cases.insert(result); }
            return run;
        } finally { active.release(); }
    }

    @lombok.Data
    @lombok.EqualsAndHashCode(callSuper = true)
    public static class EvaluationCase extends ChatRequest {
        private String caseId;
        private String expectedPoints;
        private Long userId;
        private boolean expectRefusal;
    }
}
