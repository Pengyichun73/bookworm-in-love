package com.peng.tingshu.album.api;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.peng.tingshu.album.service.AlbumInfoService;
import com.peng.tingshu.album.service.ContentPermissionService;
import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.trace.AuditLog;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.model.album.AlbumInfo;
import com.peng.tingshu.query.album.AlbumInfoQuery;
import com.peng.tingshu.vo.album.AlbumInfoVo;
import com.peng.tingshu.vo.album.AlbumListVo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "专辑管理")
@RestController
@RequestMapping("api/album/albumInfo")
@SuppressWarnings({"unchecked", "rawtypes"})
public class AlbumInfoApiController {

    @Autowired
    private AlbumInfoService albumInfoService;

    @Autowired
    private ContentPermissionService contentPermissionService;

    @Autowired(required = false)
    private com.peng.tingshu.common.rabbit.service.SearchIndexNotifications searchNotifications;

    //http://localhost:8500/api/album/albumInfo/saveAlbumInfo
    @PostMapping("/saveAlbumInfo")
    @TingshuLogin
    @Operation(summary = "保存专辑信息")
    @AuditLog(action = "ALBUM_CREATE", resourceType = "album", resourceId = "#result.data")
    public Result saveAlbumInfo(@jakarta.validation.Valid @RequestBody AlbumInfoVo albumInfoVo) {
        return Result.ok(albumInfoService.saveAlbumInfo(albumInfoVo));
    }

    //http://localhost:8500/api/album/albumInfo/findUserAlbumPage/1/10
    @PostMapping("/findUserAlbumPage/{page}/{limit}")
    @TingshuLogin
    @Operation(summary = "获取用户创作的专辑列表")
    public Result findUserAlbumPage(@PathVariable Long page,
                                    @PathVariable Long limit,
                                    @RequestBody AlbumInfoQuery albumInfoQuery) {
        // 1.构建分页对象(对返回给前端的数据进行分页)
        IPage<AlbumListVo> pageParam = new Page<>(page, limit);

        albumInfoQuery.setUserId(AuthContextHolder.getUserId());
        // 2.将分页对象传进去(未来自动给Page对象的records属性赋值：list)
        pageParam = albumInfoService.findUserAlbumPage(pageParam, albumInfoQuery);

        // 3.将分页对象返回出去
        return Result.ok(pageParam);
    }

    // Request URL: http://192.168.200.1:8500/api/album/albumInfo/getAlbumInfo/1596
    @GetMapping("/getAlbumInfo/{albumId}")
    @TingshuLogin
    @Operation(summary = "根据专辑id查询专辑信息")
    public Result getAlbumInfo(@PathVariable(value="albumId") Long albumId) {
        AlbumInfo albumInfo = albumInfoService.getAlbumInfo(albumId);
        contentPermissionService.requireOwnerOrAdmin(albumInfo.getUserId());
        return Result.ok(albumInfo);
    }

    // Request URL: http://192.168.200.1:8500/api/album/albumInfo/updateAlbumInfo/1596
    @Operation(summary = "修改专辑信息")
    @TingshuLogin
    @PutMapping("/updateAlbumInfo/{albumId}")
    @AuditLog(action = "ALBUM_UPDATE", resourceType = "album", resourceId = "#p0")
    public Result updateAlbumInfo(@PathVariable(value = "albumId") Long albumId,
                                  @RequestBody AlbumInfoVo albumInfoVo) {
        albumInfoService.updateAlbumInfo(albumId, albumInfoVo);
        return Result.ok();

    }

    // Request URL: http://192.168.200.1:8500/api/album/albumInfo/removeAlbumInfo/1596
    @Operation(summary = "根据专辑id删除专辑")
    @TingshuLogin
    @DeleteMapping("/removeAlbumInfo/{albumId}")
    @AuditLog(action = "ALBUM_REMOVE", resourceType = "album", resourceId = "#p0")
    public Result removeAlbumInfo(@PathVariable(value = "albumId") Long albumId) {

        albumInfoService.removeAlbumInfo(albumId);
        return Result.ok();
    }

    //http://localhost:8500/api/album/albumInfo/findUserAllAlbumList
    @GetMapping("/findUserAllAlbumList")
    @TingshuLogin
    @Operation(summary = "获取当前用户创建的专辑列表")
    public Result getAlbumInfo() {
        Long userId = AuthContextHolder.getUserId();
        List<AlbumInfo> albumInfoVoList = albumInfoService.findUserAllAlbumList(userId);
        return Result.ok(albumInfoVoList);
    }

    @PostMapping("/searchOutbox/{id}/replay")
    @TingshuLogin
    @Operation(summary = "恢复一条已停止的搜索索引事件")
    public Result replaySearchOutbox(@PathVariable long id) {
        contentPermissionService.requireContentAdmin();
        if (searchNotifications == null) {
            throw new com.peng.tingshu.common.execption.GuiguException(503, "搜索索引恢复未启用");
        }
        if (searchNotifications.replayDead(id) != 1) {
            throw new com.peng.tingshu.common.execption.GuiguException(404, "没有可恢复的失败索引事件");
        }
        return Result.ok();
    }
}

