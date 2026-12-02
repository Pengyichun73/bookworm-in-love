package com.peng.tingshu.live.api;

import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.live.model.LiveMicRequest;
import com.peng.tingshu.live.service.LiveMicService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "直播连麦接口")
@RestController
@RequestMapping("api/live/mic")
@SuppressWarnings({"unchecked", "rawtypes"})
public class LiveMicApiController {

    private final LiveMicService micService;

    public LiveMicApiController(LiveMicService micService) {
        this.micService = micService;
    }

    @PostMapping("/apply/{roomId}")
    @Operation(summary = "申请连麦")
    @TingshuLogin
    @com.peng.tingshu.common.trace.AuditLog(action = "MIC_APPLY", resourceType = "liveRoom", resourceId = "#p0")
    public Result<LiveMicRequest> apply(@PathVariable("roomId") Long roomId) {
        return Result.ok(micService.apply(roomId, AuthContextHolder.getUserId()));
    }

    @PostMapping("/handle/{requestId}")
    @Operation(summary = "主播处理连麦申请")
    @TingshuLogin
    @com.peng.tingshu.common.trace.AuditLog(action = "MIC_HANDLE", resourceType = "micRequest", resourceId = "#p0", decision = "#p1")
    public Result<LiveMicRequest> handle(@PathVariable("requestId") Long requestId,
                                         @RequestParam("approve") boolean approve) {
        return Result.ok(micService.handle(requestId, AuthContextHolder.getUserId(), approve));
    }

    @GetMapping("/pending/{roomId}")
    @Operation(summary = "待处理连麦申请")
    @TingshuLogin
    public Result<List<LiveMicRequest>> pending(@PathVariable("roomId") Long roomId) {
        return Result.ok(micService.pending(roomId, AuthContextHolder.getUserId()));
    }

    @GetMapping("/current/{roomId}")
    @Operation(summary = "我的连麦申请状态")
    @TingshuLogin
    public Result<LiveMicRequest> current(@PathVariable("roomId") Long roomId) {
        return Result.ok(micService.current(roomId, AuthContextHolder.getUserId()));
    }
}
