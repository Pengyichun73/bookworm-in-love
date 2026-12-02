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

    public AiEvaluationApiController(AiEvaluationService evaluationService) {
        this.evaluationService = evaluationService;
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
                    evaluationCase.setExpectedPoints(String.valueOf(map.get("expectedPoints")));
                    evaluationCase.setExpectRefusal(Boolean.parseBoolean(String.valueOf(map.get("expectRefusal"))));
                    Object userId = map.get("userId");
                    if (userId != null) {
                        evaluationCase.setUserId(Long.parseLong(String.valueOf(userId)));
                    }
                    cases.add(evaluationCase);
                }
            }
        }
        return Result.ok(evaluationService.run(datasetVersion, cases));
    }
}
