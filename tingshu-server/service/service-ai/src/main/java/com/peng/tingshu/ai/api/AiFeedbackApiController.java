package com.peng.tingshu.ai.api;

import com.peng.tingshu.ai.service.ChatAttemptService;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.util.AuthContextHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@Tag(name = "AI 客服反馈")
@RestController
@RequestMapping("api/ai")
public class AiFeedbackApiController {

    private final ChatAttemptService attempts;

    public AiFeedbackApiController(ChatAttemptService attempts) {
        this.attempts = attempts;
    }

    @PostMapping("/feedback")
    @Operation(summary = "提交或修改客服回答反馈")
    @TingshuLogin
    @com.peng.tingshu.common.trace.AuditLog(action = "AI_FEEDBACK", resourceType = "aiAnswer")
    public Result<Void> feedback(@RequestBody Map<String, Object> body) {
        if (!(body.get("traceId") instanceof String trace) || !(body.get("helpful") instanceof Boolean helpful)
                || body.get("sessionId") != null && !(body.get("sessionId") instanceof String)
                || body.get("question") != null && (!(body.get("question") instanceof String question) || question.length() > 500)
                || body.get("answerDigest") != null && (!(body.get("answerDigest") instanceof String digest) || digest.length() > 500)
                || body.get("reason") != null && !(body.get("reason") instanceof String)) {
            throw new GuiguException(400, "反馈格式无效，请检查追溯号、正文长度和反馈选项");
        }
        attempts.feedback(AuthContextHolder.getUserId(), (String) body.get("sessionId"), trace, helpful, (String) body.get("reason"));
        return Result.ok();
    }

    @DeleteMapping("/feedback/{traceId}")
    @TingshuLogin
    @com.peng.tingshu.common.trace.AuditLog(action = "AI_FEEDBACK_WITHDRAW", resourceType = "aiAnswer")
    public Result<Void> withdraw(@PathVariable String traceId, @RequestParam String sessionId) {
        attempts.feedback(AuthContextHolder.getUserId(), sessionId, traceId, null, null);
        return Result.ok();
    }
}
