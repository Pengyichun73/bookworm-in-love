package com.peng.tingshu.ai.api;

import com.peng.tingshu.ai.model.AiEvalRun;
import com.peng.tingshu.ai.service.AiEvaluationService;
import com.peng.tingshu.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@Tag(name = "AI 客服评估（内网）")
@RestController
@RequestMapping("api/ai/eval")
@SuppressWarnings({"unchecked", "rawtypes"})
public class AiEvaluationApiController {

    private final AiEvaluationService evaluationService;
    private final com.peng.tingshu.ai.service.EvaluationReviewService reviews;

    public AiEvaluationApiController(AiEvaluationService evaluationService, com.peng.tingshu.ai.service.EvaluationReviewService reviews) {
        this.evaluationService = evaluationService;
        this.reviews = reviews;
    }

    @PostMapping("/run")
    @Operation(summary = "运行金标集评估")
    public Result<AiEvalRun> run(@RequestBody Map<String, Object> body) {
        String datasetVersion = String.valueOf(body.getOrDefault("datasetVersion", "local"));
        List<AiEvaluationService.EvaluationCase> cases = new java.util.ArrayList<>();
        Object rawCases = body.get("cases");
        if (rawCases instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> map) {
                    AiEvaluationService.EvaluationCase evaluationCase = new AiEvaluationService.EvaluationCase();
                    evaluationCase.setCaseId(String.valueOf(map.get("caseId")));
                    evaluationCase.setQuestion(String.valueOf(map.get("question")));
                    evaluationCase.setExpectedPoints(map.get("expectedPoints") == null ? null : String.valueOf(map.get("expectedPoints")));
                    if (map.get("albumId") instanceof Number value) evaluationCase.setAlbumId(value.longValue());
                    if (map.get("trackId") instanceof Number value) evaluationCase.setTrackId(value.longValue());
                    if (map.get("creatorId") instanceof Number value) evaluationCase.setCreatorId(value.longValue());
                    if (map.get("rankingCategoryId") instanceof Number value) evaluationCase.setRankingCategoryId(value.longValue());
                    if (map.get("rankingDimension") instanceof String value) evaluationCase.setRankingDimension(value);
                    if (map.get("analysisMode") instanceof String value) evaluationCase.setAnalysisMode(value);
                    if (map.get("spoilerUntilMs") instanceof Number value) evaluationCase.setSpoilerUntilMs(value.longValue());
                    evaluationCase.setExpectRefusal(Boolean.parseBoolean(String.valueOf(map.get("expectRefusal"))));
                    Object userId = map.get("userId");
                    if (userId != null) {
                        evaluationCase.setUserId(Long.parseLong(String.valueOf(userId)));
                    }
                    cases.add(evaluationCase);
                }
            }
        }
        int budget = body.get("maxProviderCalls") instanceof Number value ? value.intValue() : 6;
        return Result.ok(evaluationService.run(datasetVersion, cases, Boolean.TRUE.equals(body.get("allowModelCalls")), budget));
    }

    @PostMapping("/{runId}/review")
    public Result<Void> review(@PathVariable long runId, @RequestBody com.peng.tingshu.ai.service.EvaluationReviewService.Review review) throws com.fasterxml.jackson.core.JsonProcessingException { reviews.review(runId, review); return Result.ok(); }

    @GetMapping("/{runId}/report")
    public Result<Map<String, Object>> report(@PathVariable long runId) { return Result.ok(reviews.report(runId)); }
}
