package com.peng.tingshu.user.api;

import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.trace.AuditLog;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.user.service.CreatorCertificationService;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/user/certifications")
public class CreatorCertificationApiController {
    private final CreatorCertificationService certifications;
    public CreatorCertificationApiController(CreatorCertificationService certifications) { this.certifications = certifications; }

    @GetMapping("/me")
    @TingshuLogin
    public Result<CreatorCertificationService.Stored> own() { return Result.ok(certifications.own(AuthContextHolder.getUserId())); }

    @PostMapping("/me")
    @TingshuLogin
    @AuditLog(action = "CERTIFICATION_APPLY", resourceType = "user")
    public Result<CreatorCertificationService.Stored> apply(@RequestBody CreatorCertificationService.Application body) {
        return Result.ok(certifications.apply(AuthContextHolder.getUserId(), body));
    }

    @GetMapping("/public/{userId}")
    public Result<Map<String, String>> badge(@PathVariable Long userId) { return Result.ok(certifications.badge(userId)); }

    @GetMapping("/review")
    @TingshuLogin
    public Result<List<CreatorCertificationService.Stored>> list(@RequestParam(defaultValue = "0") long after) {
        return Result.ok(certifications.list(AuthContextHolder.getUserId(), after));
    }

    @PostMapping("/review/{userId}")
    @TingshuLogin
    @AuditLog(action = "CERTIFICATION_REVIEW", resourceType = "user", resourceId = "#p0")
    public Result<CreatorCertificationService.Stored> review(@PathVariable Long userId, @RequestBody CreatorCertificationService.Review body) {
        return Result.ok(certifications.review(AuthContextHolder.getUserId(), userId, body));
    }
}
