package com.peng.tingshu.user.api;

import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.rabbit.service.SearchIndexNotifications;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.trace.AuditLog;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.user.mapper.WebUserRoleMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/user/searchOutbox")
public class SearchOutboxApiController {
    private final WebUserRoleMapper roles;
    private final ObjectProvider<SearchIndexNotifications> notifications;

    public SearchOutboxApiController(WebUserRoleMapper roles, ObjectProvider<SearchIndexNotifications> notifications) {
        this.roles = roles;
        this.notifications = notifications;
    }

    @PostMapping("/{id}/replay")
    @TingshuLogin
    @AuditLog(action = "USER_SEARCH_OUTBOX_REPLAY", resourceType = "searchOutbox", resourceId = "#p0")
    public Result<Void> replay(@PathVariable long id) {
        Long userId = AuthContextHolder.getUserId();
        if (userId == null) throw new GuiguException(208, "请先登录");
        var assignedRoles = roles.findRoles(userId);
        if (assignedRoles == null || !assignedRoles.contains("SUPER_ADMIN")) {
            throw new GuiguException(403, "需要超级管理员权限");
        }
        SearchIndexNotifications publisher = notifications.getIfAvailable();
        if (publisher == null) throw new GuiguException(503, "搜索索引恢复未启用");
        if (publisher.replayDead(id) != 1) {
            throw new GuiguException(404, "没有可恢复的失败索引事件");
        }
        return Result.ok();
    }
}
