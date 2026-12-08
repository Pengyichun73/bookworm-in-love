package com.peng.tingshu.user.api;

import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.trace.AuditLog;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.user.service.WebAuthService;
import com.peng.tingshu.user.service.TurnstileVerifier;
import com.peng.tingshu.user.vo.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@Tag(name = "网页账号与第三方扫码认证")
@RestController
@RequestMapping("/api/user/auth")
public class WebAuthApiController {

    private final WebAuthService webAuthService;
    private final TurnstileVerifier turnstileVerifier;

    public WebAuthApiController(WebAuthService webAuthService, TurnstileVerifier turnstileVerifier) {
        this.webAuthService = webAuthService;
        this.turnstileVerifier = turnstileVerifier;
    }

    @PostMapping("/register")
    @Operation(summary = "网页账号注册")
    @AuditLog(action = "USER_REGISTER", resourceType = "user")
    public Result<Map<String, Object>> register(@RequestBody WebRegisterRequest request) {
        turnstileVerifier.verify(request.getTurnstileToken(), "signup");
        return Result.ok(webAuthService.register(request));
    }

    @PostMapping("/login")
    @Operation(summary = "网页账号密码登录")
    @AuditLog(action = "USER_LOGIN", resourceType = "user")
    public Result<Map<String, Object>> login(@RequestBody WebLoginRequest request) {
        turnstileVerifier.verify(request.getTurnstileToken(), "login");
        return Result.ok(webAuthService.login(request));
    }

    @PostMapping("/logout")
    @Operation(summary = "退出登录并撤销令牌")
    @TingshuLogin
    @AuditLog(action = "USER_LOGOUT", resourceType = "user")
    public Result<Void> logout() {
        webAuthService.logout(AuthContextHolder.getUserId(), AuthContextHolder.getOpenId());
        return Result.ok();
    }

    @GetMapping("/me")
    @Operation(summary = "获取当前登录用户脱敏资料")
    @TingshuLogin
    public Result<AuthUserVo> me() {
        return Result.ok(webAuthService.currentUser(AuthContextHolder.getUserId()));
    }

    @PostMapping("/admin/users/{userId}/status")
    @TingshuLogin
    @AuditLog(action = "USER_STATUS_CHANGE", resourceType = "user", resourceId = "#p0")
    public Result<Void> setUserStatus(@PathVariable Long userId, @RequestBody Map<String, Boolean> body) {
        if (body.get("enabled") == null) {
            throw new com.peng.tingshu.common.execption.GuiguException(400, "enabled 不能为空");
        }
        webAuthService.setUserEnabled(AuthContextHolder.getUserId(), userId, body.get("enabled"));
        return Result.ok();
    }

    @PostMapping("/profile")
    @Operation(summary = "更新个人资料")
    @TingshuLogin
    @AuditLog(action = "USER_UPDATE", resourceType = "user")
    public Result<AuthUserVo> updateProfile(@RequestBody Map<String, String> body) {
        return Result.ok(webAuthService.updateProfile(
                AuthContextHolder.getUserId(),
                body.get("nickname"),
                body.get("avatarUrl"),
                body.get("intro"), body.containsKey("heroBgUrl") || body.containsKey("heroBgType"),
                body.get("heroBgUrl"), body.get("heroBgType")));
    }

    @PostMapping("/password")
    @Operation(summary = "修改或设置登录密码")
    @TingshuLogin
    @AuditLog(action = "USER_PASSWORD_CHANGE", resourceType = "user")
    public Result<Map<String, Object>> changePassword(@RequestBody PasswordUpdateRequest request) {
        return Result.ok(webAuthService.changePassword(AuthContextHolder.getUserId(), request));
    }

    @GetMapping("/oauth/providers")
    @Operation(summary = "查询微信/QQ 网页扫码登录配置状态")
    public Result<List<OAuthProviderStatusVo>> providers() {
        return Result.ok(webAuthService.listOAuthProviders());
    }

    @GetMapping("/oauth/{provider}/authorize")
    @Operation(summary = "获取微信/QQ 官方扫码授权地址")
    public Result<Map<String, Object>> authorize(@PathVariable("provider") String provider) {
        return Result.ok(webAuthService.buildOAuthAuthorizeUrl(provider));
    }

    @PostMapping("/oauth/{provider}/callback")
    @Operation(summary = "处理微信/QQ 扫码回调并签发令牌")
    @AuditLog(action = "USER_OAUTH_LOGIN", resourceType = "user", resourceId = "#p0")
    public Result<Map<String, Object>> callback(
            @PathVariable("provider") String provider,
            @RequestBody OAuthCallbackRequest request) {
        return Result.ok(webAuthService.handleOAuthCallback(provider, request));
    }
}
