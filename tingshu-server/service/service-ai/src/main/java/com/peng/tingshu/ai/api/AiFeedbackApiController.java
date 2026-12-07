package com.peng.tingshu.ai.api;

import com.peng.tingshu.ai.mapper.AiFeedbackMapper;
import com.peng.tingshu.ai.model.AiFeedback;
import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.util.AuthContextHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

import java.util.Date;

@Tag(name = "AI 客服反馈")
@RestController
@RequestMapping("api/ai")
@SuppressWarnings({"unchecked", "rawtypes"})
public class AiFeedbackApiController {

    private final AiFeedbackMapper feedbackMapper;

    public AiFeedbackApiController(AiFeedbackMapper feedbackMapper) {
        this.feedbackMapper = feedbackMapper;
    }

    @PostMapping("/feedback")
    @Operation(summary = "提交客服回答反馈")
    @TingshuLogin(required = false)
    @com.peng.tingshu.common.trace.AuditLog(action = "AI_FEEDBACK", resourceType = "aiAnswer")
    public Result<Void> feedback(@RequestBody java.util.Map<String, Object> body) {
        if (!(body.get("traceId") instanceof String trace) || !trace.matches("[a-fA-F0-9]{32}")
                || !(body.get("question") instanceof String question) || question.length() > 500
                || !(body.get("answerDigest") instanceof String digest) || digest.length() > 500
                || !(body.get("helpful") instanceof Boolean)
                || body.get("reason") != null && (!(body.get("reason") instanceof String reason) || reason.length() > 500)) {
            throw new com.peng.tingshu.common.execption.GuiguException(400, "反馈格式无效，请检查追溯号、正文长度和反馈选项");
        }
        AiFeedback feedback = new AiFeedback();
        feedback.setUserId(AuthContextHolder.getUserId());
        feedback.setTraceId(String.valueOf(body.get("traceId")));
        feedback.setQuestion(String.valueOf(body.get("question")));
        feedback.setAnswerDigest(String.valueOf(body.get("answerDigest")));
        feedback.setHelpful(Boolean.parseBoolean(String.valueOf(body.get("helpful"))) ? 1 : 0);
        feedback.setReason(body.get("reason") == null ? null : String.valueOf(body.get("reason")));
        feedback.setCreateTime(new Date());
        feedbackMapper.insert(feedback);
        return Result.ok();
    }
}
