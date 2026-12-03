package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.mapper.AiEvalCaseResultMapper;
import com.peng.tingshu.ai.mapper.AiEvalRunMapper;
import com.peng.tingshu.ai.model.AiEvalCaseResult;
import com.peng.tingshu.ai.model.AiEvalRun;
import com.peng.tingshu.ai.vo.ChatRequest;
import com.peng.tingshu.ai.vo.ChatResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * 金标集评估：结果只做留档与告警，不阻断发布。
 */
@Slf4j
@Service
public class AiEvaluationService {

    private final AiChatService aiChatService;
    private final AiEvalRunMapper runMapper;
    private final AiEvalCaseResultMapper caseResultMapper;
    private final AiKnowledgeMetrics metrics;

    public AiEvaluationService(AiChatService aiChatService,
                               AiEvalRunMapper runMapper,
                               AiEvalCaseResultMapper caseResultMapper, AiKnowledgeMetrics metrics) {
        this.aiChatService = aiChatService;
        this.runMapper = runMapper;
        this.caseResultMapper = caseResultMapper;
        this.metrics = metrics;
    }

    public AiEvalRun run(String datasetVersion, List<EvaluationCase> cases) {
        List<AiEvalCaseResult> results = new ArrayList<>();
        List<Long> latencies = new ArrayList<>();
        int citationHits = 0;
        int answerHits = 0;
        int hallucinations = 0;
        int toolSuccess = 0;
        int refusalCorrect = 0;
        long reportedTokens = 0;
        boolean tokensComplete = true;

        for (EvaluationCase item : cases) {
            ChatRequest request = new ChatRequest();
            request.setSessionId("eval-" + item.getCaseId());
            request.setQuestion(item.getQuestion());

            metrics.beginRequest();
            ChatResponse response;
            Map<String, Object> usage;
            try {
                response = aiChatService.chat(request, item.getUserId(), "eval");
            } finally {
                usage = metrics.endRequest();
            }
            reportedTokens += ((Number) usage.get("reportedTokens")).longValue();
            tokensComplete &= Boolean.TRUE.equals(usage.get("usageComplete"));
            boolean hit = response.getCitations() != null && !response.getCitations().isEmpty();
            boolean answerHit = coversExpectedPoints(response.getAnswer(), item.getExpectedPoints());
            boolean hallucination = containsUngroundedNumbers(response.getAnswer(), response);

            AiEvalCaseResult result = new AiEvalCaseResult();
            result.setCaseId(item.getCaseId());
            result.setQuestion(item.getQuestion());
            result.setExpectedPoints(item.getExpectedPoints());
            result.setAnswer(response.getAnswer());
            result.setCitationHit(hit);
            result.setHallucination(hallucination);
            result.setToolSuccess(response.getToolsUsed() != null && !response.getToolsUsed().isEmpty());
            result.setRefusalCorrect(item.isExpectRefusal()
                    && response.getAnswer() != null
                    && response.getAnswer().contains("未查到"));
            result.setLatencyMs(response.getLatencyMs());
            results.add(result);

            citationHits += hit ? 1 : 0;
            answerHits += answerHit ? 1 : 0;
            hallucinations += hallucination ? 1 : 0;
            toolSuccess += Boolean.TRUE.equals(result.getToolSuccess()) ? 1 : 0;
            refusalCorrect += Boolean.TRUE.equals(result.getRefusalCorrect()) ? 1 : 0;
            latencies.add(response.getLatencyMs());
        }

        int total = Math.max(cases.size(), 1);
        AiEvalRun run = new AiEvalRun();
        run.setDatasetVersion(datasetVersion);
        run.setCaseCount(cases.size());
        run.setAnswerAccuracy(rate(answerHits, total));
        run.setCitationHitRate(rate(citationHits, total));
        run.setHallucinationRate(rate(hallucinations, total));
        run.setToolSuccessRate(rate(toolSuccess, total));
        run.setRefusalCorrectness(rate(refusalCorrect, total));
        latencies.sort(Long::compareTo);
        run.setP50LatencyMs(percentile(latencies, 50));
        run.setP95LatencyMs(percentile(latencies, 95));
        run.setAvgTokens(tokensComplete && !cases.isEmpty() ? BigDecimal.valueOf(reportedTokens).divide(BigDecimal.valueOf(cases.size()), 2, RoundingMode.HALF_UP) : null);
        run.setCreateTime(new Date());
        runMapper.insert(run);

        results.forEach(result -> {
            result.setRunId(run.getId());
            caseResultMapper.insert(result);
        });

        if (run.getHallucinationRate().compareTo(new BigDecimal("0.03")) > 0) {
            log.warn("AI 客服评估幻觉率偏高: {}, runId={}", run.getHallucinationRate(), run.getId());
        }
        return run;
    }

    private boolean containsUngroundedNumbers(String answer, ChatResponse response) {
        if (answer == null) {
            return false;
        }
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("\\d{6,}").matcher(answer);
        while (matcher.find()) {
            String number = matcher.group();
            boolean inCitation = response.getCitations() != null && response.getCitations().stream()
                    .anyMatch(citation -> citation.getSnippet() != null && citation.getSnippet().contains(number));
            if (!inCitation) {
                return true;
            }
        }
        return false;
    }

    private boolean coversExpectedPoints(String answer, String expectedPoints) {
        if (expectedPoints == null || expectedPoints.isBlank()) {
            return true;
        }
        if (answer == null || answer.isBlank()) {
            return false;
        }
        String[] points = expectedPoints.split("[;；,，|]");
        int hit = 0;
        int total = 0;
        for (String point : points) {
            String trimmed = point.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            total++;
            if (answer.contains(trimmed)) {
                hit++;
            }
        }
        return total > 0 && (double) hit / total >= 0.6;
    }

    private BigDecimal rate(int numerator, int denominator) {
        return BigDecimal.valueOf(numerator)
                .divide(BigDecimal.valueOf(denominator), 4, RoundingMode.HALF_UP);
    }

    private Long percentile(List<Long> sorted, int percentile) {
        if (sorted.isEmpty()) {
            return 0L;
        }
        int index = (int) Math.ceil(percentile / 100.0 * sorted.size()) - 1;
        return sorted.get(Math.max(0, Math.min(index, sorted.size() - 1)));
    }

    @lombok.Data
    public static class EvaluationCase {
        private String caseId;
        private String question;
        private String expectedPoints;
        private Long userId;
        private boolean expectRefusal;
    }
}
