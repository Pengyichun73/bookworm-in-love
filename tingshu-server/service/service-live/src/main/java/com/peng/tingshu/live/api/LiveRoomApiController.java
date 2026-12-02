package com.peng.tingshu.live.api;

import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.live.service.LiveRoomService;
import com.peng.tingshu.live.vo.LiveRoomCreateVo;
import com.peng.tingshu.live.vo.LiveRoomVo;
import com.peng.tingshu.live.vo.LiveScheduleVo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "直播间接口")
@RestController
@RequestMapping("api/live/liveRoom")
@SuppressWarnings({"unchecked", "rawtypes"})
public class LiveRoomApiController {

    private final LiveRoomService liveRoomService;

    public LiveRoomApiController(LiveRoomService liveRoomService) {
        this.liveRoomService = liveRoomService;
    }

    @GetMapping("/findLiveList")
    @Operation(summary = "获取直播间列表")
    public Result<List<LiveRoomVo>> findLiveList() {
        return Result.ok(liveRoomService.findLiveList());
    }

    @GetMapping("/getById/{id}")
    @Operation(summary = "根据id获取直播间信息")
    @TingshuLogin(required = false)
    public Result<LiveRoomVo> getById(@PathVariable("id") Long id) {
        return Result.ok(liveRoomService.getById(id, AuthContextHolder.getUserId()));
    }

    @GetMapping("/getCurrentLive")
    @Operation(summary = "获取当前用户的直播间")
    @TingshuLogin
    public Result<LiveRoomVo> getCurrentLive() {
        return Result.ok(liveRoomService.getCurrentLive(AuthContextHolder.getUserId()));
    }

    @PostMapping("/saveLiveRoom")
    @Operation(summary = "创建直播间")
    @TingshuLogin
    @com.peng.tingshu.common.trace.AuditLog(action = "LIVE_CREATE", resourceType = "liveRoom", resourceId = "#result.data.id")
    public Result<LiveRoomVo> saveLiveRoom(@RequestBody LiveRoomCreateVo createVo) {
        return Result.ok(liveRoomService.saveLiveRoom(createVo, AuthContextHolder.getUserId()));
    }

    @GetMapping("/schedule/today")
    @Operation(summary = "今日直播排期")
    public Result<List<LiveScheduleVo>> todaySchedule() {
        return Result.ok(liveRoomService.todaySchedule());
    }

    @GetMapping("/currentUserId")
    @Operation(summary = "当前登录用户id")
    @TingshuLogin(required = false)
    public Result<Long> currentUserId() {
        return Result.ok(AuthContextHolder.getUserId());
    }
}
