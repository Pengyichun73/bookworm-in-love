package com.peng.tingshu.ai.api;

import com.peng.tingshu.ai.service.AiChatService;
import com.peng.tingshu.ai.vo.ChatRequest;
import com.peng.tingshu.ai.vo.ChatResponse;
import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.util.AuthContextHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;

@Tag(name = "AI 客服接口")
@RestController
@RequestMapping("api/ai")
@SuppressWarnings({"unchecked", "rawtypes"})
public class AiChatApiController {

    private final AiChatService aiChatService;
    private final com.peng.tingshu.ai.service.AiKnowledgeMetrics metrics;

    public AiChatApiController(AiChatService aiChatService, com.peng.tingshu.ai.service.AiKnowledgeMetrics metrics) {
        this.aiChatService = aiChatService;
        this.metrics = metrics;
    }

    @PostMapping("/chat")
    @Operation(summary = "AI 客服问答")
    @TingshuLogin(required = false)
    public Result<ChatResponse> chat(@RequestBody ChatRequest request, HttpServletRequest servletRequest) {
        String ip = servletRequest.getHeader("X-Forwarded-For");
        if (ip == null || ip.isBlank()) {
            ip = servletRequest.getRemoteAddr();
        }
        long start = System.nanoTime();
        metrics.beginRequest();
        ChatResponse response = null;
        try {
            response = aiChatService.chat(request, AuthContextHolder.getUserId(), ip);
            return Result.ok(response);
        } finally {
            metrics.saveRequest(response, (System.nanoTime() - start) / 1_000_000, metrics.endRequest());
        }
    }
}
