package com.peng.tingshu.ai.api;

import com.peng.tingshu.ai.service.ChatSessionService;
import com.peng.tingshu.ai.service.ChatAttemptService;
import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.util.AuthContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("api/ai/sessions")
public class AiSessionApiController {
    private final ChatSessionService sessions;
    private final ChatAttemptService attempts;
    public AiSessionApiController(ChatSessionService sessions, ChatAttemptService attempts) {
        this.sessions = sessions;
        this.attempts = attempts;
    }

    @ModelAttribute
    public void preventCaching(jakarta.servlet.http.HttpServletResponse response) { response.setHeader("Cache-Control", "private, no-store"); }

    @GetMapping
    @TingshuLogin
    public Result<List<Map<String, Object>>> list(@RequestParam(defaultValue = "30") int limit) {
        return Result.ok(sessions.list(AuthContextHolder.getUserId(), limit));
    }

    @GetMapping("/{sessionId}/messages")
    @TingshuLogin
    public Result<List<Map<String, Object>>> messages(@PathVariable String sessionId) {
        return Result.ok(sessions.messages(AuthContextHolder.getUserId(), sessionId));
    }

    @GetMapping("/{sessionId}/questions")
    @TingshuLogin
    public Result<List<Map<String, Object>>> questions(@PathVariable String sessionId) {
        return Result.ok(sessions.questions(AuthContextHolder.getUserId(), sessionId));
    }

    @PostMapping("/{sessionId}/answers/{traceId}/continue")
    @TingshuLogin
    public Result<Map<String, Object>> continueFrom(@PathVariable String sessionId, @PathVariable String traceId) {
        String target = attempts.continueFrom(AuthContextHolder.getUserId(), sessionId, traceId);
        return Result.ok(Map.of("sessionId", target, "branched", !target.equals(sessionId)));
    }

    @DeleteMapping("/{sessionId}")
    @TingshuLogin
    public Result<Void> delete(@PathVariable String sessionId) {
        sessions.delete(AuthContextHolder.getUserId(), sessionId);
        return Result.ok();
    }
}
