package com.peng.tingshu.user.api;

import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.user.service.OfficialPlaylistService;
import com.peng.tingshu.vo.user.OfficialPlaylist;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/user/recommendations")
public class OfficialPlaylistApiController {
    private final OfficialPlaylistService playlists;

    public OfficialPlaylistApiController(OfficialPlaylistService playlists) {
        this.playlists = playlists;
    }

    @GetMapping("/styles")
    @TingshuLogin
    public Result<List<OfficialPlaylist.StyleOption>> styles() {
        return Result.ok(playlists.styles());
    }

    @GetMapping("/daily")
    @TingshuLogin
    public Result<OfficialPlaylist> daily() {
        return Result.ok(playlists.playlist(AuthContextHolder.getUserId(), "daily", null, false));
    }

    @PostMapping("/daily/refresh")
    @TingshuLogin
    public Result<OfficialPlaylist> refreshDaily() {
        return Result.ok(playlists.playlist(AuthContextHolder.getUserId(), "daily", null, true));
    }

    @GetMapping("/radar")
    @TingshuLogin
    public Result<OfficialPlaylist> radar() {
        return Result.ok(playlists.playlist(AuthContextHolder.getUserId(), "radar", null, false));
    }

    @PostMapping("/radar/refresh")
    @TingshuLogin
    public Result<OfficialPlaylist> refreshRadar() {
        return Result.ok(playlists.playlist(AuthContextHolder.getUserId(), "radar", null, true));
    }

    @GetMapping("/style/{category3Id}")
    @TingshuLogin
    public Result<OfficialPlaylist> style(@PathVariable Long category3Id) {
        return Result.ok(playlists.playlist(AuthContextHolder.getUserId(), "style", category3Id, false));
    }

    @PostMapping("/style/{category3Id}/refresh")
    @TingshuLogin
    public Result<OfficialPlaylist> refreshStyle(@PathVariable Long category3Id) {
        return Result.ok(playlists.playlist(AuthContextHolder.getUserId(), "style", category3Id, true));
    }
}
