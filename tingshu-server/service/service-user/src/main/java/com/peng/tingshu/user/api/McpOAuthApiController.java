package com.peng.tingshu.user.api;

import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.user.service.McpOAuthService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping({"/oauth", "/api/user/mcp/oauth"})
public class McpOAuthApiController {
    private final McpOAuthService oauth;

    public McpOAuthApiController(McpOAuthService oauth) { this.oauth = oauth; }

    private void requireEnabled() {
        if (!oauth.enabled()) throw new com.peng.tingshu.common.execption.GuiguException(503, "MCP 授权服务尚未启用");
    }

    @GetMapping("/.well-known/oauth-authorization-server")
    public Map<String, Object> metadata() { return oauth.metadata(); }

    @GetMapping("/jwks")
    public Map<String, Object> jwks() { return oauth.jwks(); }

    @GetMapping("/authorize")
    public void authorize(@RequestParam Map<String, String> query, HttpServletResponse response) throws IOException {
        String requestId = oauth.begin(query);
        response.sendRedirect(oauth.consentRedirect(requestId));
    }

    @GetMapping("/consent")
    @TingshuLogin
    public Result<Map<String, Object>> consent(@RequestParam String request) { return Result.ok(oauth.consent(request)); }

    @PostMapping("/approve")
    @TingshuLogin
    public Result<Map<String, String>> approve(@RequestParam String request, @RequestParam(required = false) List<String> scopes) {
        return Result.ok(Map.of("redirect", oauth.approve(request, scopes == null ? List.of() : scopes, AuthContextHolder.getUserId())));
    }

    @PostMapping(value = "/token", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public Map<String, Object> token(@RequestParam Map<String, String> form) { return oauth.token(form); }

    @GetMapping("/connections")
    @TingshuLogin
    public Result<List<Map<String, Object>>> connections() {
        requireEnabled();
        return Result.ok(oauth.connections(AuthContextHolder.getUserId()));
    }

    @PostMapping("/connections/revoke")
    @TingshuLogin
    public Result<Void> revokeConnection(@RequestParam(required = false) String family, @RequestParam(defaultValue = "false") boolean all) {
        requireEnabled();
        long userId = AuthContextHolder.getUserId();
        if (all) oauth.revokeSubject(userId);
        else oauth.revokeFamily(userId, family);
        return Result.ok();
    }

    @PostMapping("/connections/scopes")
    @TingshuLogin
    public Result<Void> revokeScopes(@RequestParam String family, @RequestParam(required = false) List<String> scopes) {
        requireEnabled();
        oauth.blockScopes(AuthContextHolder.getUserId(), family, scopes);
        return Result.ok();
    }

    @PostMapping("/inspect")
    public Map<String, Object> inspect(@RequestHeader(value = "Authorization", required = false) String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) throw new com.peng.tingshu.common.execption.GuiguException(401, "MCP 授权缺失");
        return oauth.inspect(authorization.substring(7).trim());
    }

    @PostMapping(value = "/revoke", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public Result<Void> revoke(@RequestParam String token, @RequestParam("client_id") String clientId) {
        oauth.revoke(token, clientId);
        return Result.ok();
    }
}
