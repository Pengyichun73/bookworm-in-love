package com.peng.tingshu.live.api;

import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.live.service.LiveRoomService;
import com.peng.tingshu.model.live.LiveTag;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "直播标签接口")
@RestController
@RequestMapping("api/live/liveTag")
@SuppressWarnings({"unchecked", "rawtypes"})
public class LiveTagApiController {

    private final LiveRoomService liveRoomService;

    public LiveTagApiController(LiveRoomService liveRoomService) {
        this.liveRoomService = liveRoomService;
    }

    @GetMapping("/findAllLiveTag")
    @Operation(summary = "获取直播标签列表")
    public Result<List<LiveTag>> findAllLiveTag() {
        return Result.ok(liveRoomService.findAllTags());
    }
}
