package com.peng.tingshu.search.api;

import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.trace.AuditLog;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.search.service.SearchFailureStore;
import com.peng.tingshu.user.client.UserInfoFeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/search/admin/failures")
public class SearchFailureApiController {
    private final SearchFailureStore failures;
    private final UserInfoFeignClient users;

    public SearchFailureApiController(SearchFailureStore failures, UserInfoFeignClient users) {
        this.failures = failures;
        this.users = users;
    }

    @PostMapping("/replay-one")
    @TingshuLogin
    @AuditLog(action = "SEARCH_FAILURE_REPLAY", resourceType = "searchFailureQueue")
    public Result<Map<String, Object>> replayOne() throws Exception {
        Long userId = AuthContextHolder.getUserId();
        if (userId == null) throw new GuiguException(208, "请先登录");
        var permission = users.isContentAdmin(userId);
        if (permission == null || !Integer.valueOf(200).equals(permission.getCode())) {
            throw new GuiguException(503, "权限校验服务暂不可用");
        }
        if (!Boolean.TRUE.equals(permission.getData())) {
            throw new GuiguException(403, "需要超级管理员权限");
        }
        boolean replayed = failures.replayOne();
        return Result.ok(Map.of("replayed", replayed));
    }
}
