package com.peng.tingshu.live.api;

import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.live.service.LiveFollowService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "直播关注接口")
@RestController
@RequestMapping("api/live/follow")
@SuppressWarnings({"unchecked", "rawtypes"})
public class LiveFollowApiController {

    private final LiveFollowService followService;

    public LiveFollowApiController(LiveFollowService followService) {
        this.followService = followService;
    }

    @PostMapping("/{hostId}")
    @Operation(summary = "关注主播")
    @TingshuLogin
    @com.peng.tingshu.common.trace.AuditLog(action = "LIVE_FOLLOW", resourceType = "host", resourceId = "#p0")
    public Result<Boolean> follow(@PathVariable("hostId") Long hostId) {
        return Result.ok(followService.follow(hostId, AuthContextHolder.getUserId()));
    }

    @DeleteMapping("/{hostId}")
    @Operation(summary = "取消关注主播")
    @TingshuLogin
    @com.peng.tingshu.common.trace.AuditLog(action = "LIVE_UNFOLLOW", resourceType = "host", resourceId = "#p0")
    public Result<Boolean> unfollow(@PathVariable("hostId") Long hostId) {
        return Result.ok(followService.unfollow(hostId, AuthContextHolder.getUserId()));
    }

    @GetMapping("/status/{hostId}")
    @Operation(summary = "是否已关注主播")
    @TingshuLogin(required = false)
    public Result<Boolean> status(@PathVariable("hostId") Long hostId) {
        return Result.ok(followService.isFollowing(hostId, AuthContextHolder.getUserId()));
    }

    @GetMapping("/list")
    @Operation(summary = "我关注的主播")
    @TingshuLogin
    public Result<List<Long>> list() {
        return Result.ok(followService.listHostIds(AuthContextHolder.getUserId()));
    }
}
