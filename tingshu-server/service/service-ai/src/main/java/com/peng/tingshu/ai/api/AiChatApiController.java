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

    public AiChatApiController(AiChatService aiChatService) {
        this.aiChatService = aiChatService;
    }

    @PostMapping("/chat")
    @Operation(summary = "AI 客服问答")
    @TingshuLogin(required = false)
    public Result<ChatResponse> chat(@RequestBody ChatRequest request, HttpServletRequest servletRequest) {
        String ip = servletRequest.getHeader("X-Forwarded-For");
        if (ip == null || ip.isBlank()) {
            ip = servletRequest.getRemoteAddr();
        }
        return Result.ok(aiChatService.chat(request, AuthContextHolder.getUserId(), ip));
    }
}
