package com.peng.tingshu.album.rpc;


import com.peng.tingshu.album.service.AlbumInfoService;
import com.peng.tingshu.album.service.BaseCategoryService;
import com.peng.tingshu.album.service.TrackInfoService;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.model.album.AlbumInfo;
import com.peng.tingshu.model.album.BaseCategory3;
import com.peng.tingshu.model.album.BaseCategoryView;
import com.peng.tingshu.model.album.TrackInfo;
import com.peng.tingshu.vo.album.AlbumStatVo;
import com.peng.tingshu.vo.album.BatchCoverQuery;
import com.peng.tingshu.vo.album.BatchCoverResult;
import com.peng.tingshu.vo.album.TrackListVo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;


@RestController
@RequestMapping("/rpc/inner/albuminfo")
public class AlbumInfoRpcController {
    @GetMapping("/search/creators/{userId}/albums")
    public Result<List<Long>> creatorSearchAlbumIds(@PathVariable long userId,
            @RequestParam(defaultValue = "0") long afterId, @RequestParam(defaultValue = "100") int limit) {
        if (userId <= 0 || afterId < 0 || limit < 1 || limit > 100) {
            throw new com.peng.tingshu.common.execption.GuiguException(400, "创作者索引分页参数无效");
        }
        var albums = albumInfoService.list(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<AlbumInfo>()
                .select(AlbumInfo::getId).eq(AlbumInfo::getUserId, userId)
                .eq(AlbumInfo::getIsOpen, "1").eq(AlbumInfo::getStatus, "0301")
                .gt(AlbumInfo::getId, afterId).orderByAsc(AlbumInfo::getId).last("LIMIT " + limit));
        return Result.ok(albums.stream().map(AlbumInfo::getId).toList());
    }

    @Autowired
    private com.peng.tingshu.album.service.PublicSongLookup songLookup;

    @GetMapping("/songs")
    public Result<List<com.peng.tingshu.vo.album.PublicSongMatch>> songs(
            @RequestParam String mode, @RequestParam String term, @RequestParam long trackId) {
        return Result.ok(songLookup.find(mode, term, trackId));
    }
    @Autowired
    private com.peng.tingshu.album.service.PublicCoverService publicCovers;

    @PostMapping("/covers/batch")
    public Result<BatchCoverResult> batchCovers(@RequestBody BatchCoverQuery query) {
        return Result.ok(publicCovers.lookup(query));
    }

    @Autowired
    private com.peng.tingshu.album.service.KnowledgeSourceService knowledgeSources;
    @Autowired
    private com.peng.tingshu.album.service.KnowledgeOutbox knowledgeOutbox;

    @GetMapping("/knowledge/events")
    public Result<java.util.Map<String, Object>> knowledgeEvents() {
        return Result.ok(knowledgeOutbox.status());
    }

    @PostMapping("/knowledge/events/{id}/retry")
    public Result<Void> retryKnowledgeEvent(@PathVariable long id) {
        knowledgeOutbox.retry(id);
        return Result.ok();
    }

    @GetMapping("/knowledge/changes")
    public Result<com.peng.tingshu.vo.album.KnowledgeSourcePage> knowledgeChanges(
            @RequestParam String afterTime, @RequestParam long afterId,
            @RequestParam(required = false) String upperTime, @RequestParam(defaultValue = "100") int limit) {
        return Result.ok(knowledgeSources.changes(afterTime, afterId, upperTime, limit));
    }

    @GetMapping("/knowledge/{id}")
    public Result<com.peng.tingshu.vo.album.KnowledgeSourceSnapshot> knowledgeSnapshot(@PathVariable Long id) {
        return Result.ok(knowledgeSources.snapshot(id));
    }

    @PostMapping("/knowledge/snapshots")
    public Result<List<com.peng.tingshu.vo.album.KnowledgeSourceSnapshot>> knowledgeSnapshots(@RequestBody List<Long> ids) {
        return Result.ok(knowledgeSources.snapshots(ids));
    }
    @Autowired
    private com.peng.tingshu.album.service.PurchaseStatisticsService purchaseStatistics;

    @PostMapping("/recordPurchase")
    public Result<Long> recordPurchase(@RequestBody com.peng.tingshu.vo.user.UserPaidRecordVo record) {
        return Result.ok(purchaseStatistics.record(record));
    }

    @Autowired
    private AlbumInfoService albumInfoService;

    @Autowired
    private BaseCategoryService baseCategoryService;

    @Autowired
    private TrackInfoService trackInfoService;


    @GetMapping("/getAlbumInfoAndAttrValue/{albumId}")
    Result<AlbumInfo> getAlbumInfoAndAttrValue(@PathVariable(value = "albumId") Long albumId) {
        AlbumInfo albumInfo = albumInfoService.getAlbumInfo(albumId);
        return Result.ok(albumInfo);
    }

    @GetMapping("/getAlbumCategory/{albumId}")
    Result<BaseCategoryView> getAlbumCategory(@PathVariable(value = "albumId") Long albumId) {
        BaseCategoryView baseCategoryView = baseCategoryService.getAlbumCategory(albumId);
        return Result.ok(baseCategoryView);
    }


    @GetMapping("/getAlbumStat/{albumId}")
    Result<AlbumStatVo> getAlbumStat(@PathVariable(value = "albumId") Long albumId) {
        AlbumStatVo albumStatVo = albumInfoService.getAlbumStat(albumId);
        return Result.ok(albumStatVo);
    }

    @GetMapping("/getBaseCategory3ListByC1Id/{albumId}")
    Result<List<BaseCategory3>> getBaseCategory3ListByC1Id(@PathVariable(value = "albumId") Long c1Id) {
        List<BaseCategory3> topBaseCategory3 = baseCategoryService.findTopBaseCategory3(c1Id);
        return Result.ok(topBaseCategory3);
    }

    @GetMapping("/getAllCategory1Id")
    Result<List<Long>> getAllCategory1Id() {
        List<Long> c1Ids = baseCategoryService.getAllCategory1Id();
        return Result.ok(c1Ids);
    }

    @PostMapping("/getTrackListByIds")
    Result<List<TrackListVo>> getTrackListByIds(@RequestBody List<Long> trackIdList) {
        List<TrackListVo> trackListVoList = trackInfoService.getTrackListByIds(trackIdList);
        return Result.ok(trackListVoList);
    }

    @GetMapping("/getTrackListByAlbumId/{albumId}")
    Result<List<TrackListVo>> getTrackListByAlbumId(@PathVariable(value = "albumId") Long albumId) {
        List<TrackInfo> tracks = trackInfoService.list(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<TrackInfo>()
                .eq(TrackInfo::getAlbumId, albumId)
                .eq(TrackInfo::getIsDeleted, 0));
        List<TrackListVo> result = tracks.stream().map(t -> {
            TrackListVo vo = new TrackListVo();
            vo.setTrackId(t.getId());
            vo.setAlbumId(t.getAlbumId());
            vo.setTrackTitle(t.getTrackTitle());
            vo.setCoverUrl(t.getCoverUrl());
            vo.setStatus(t.getStatus());
            vo.setIsOpen(t.getIsOpen());
            return vo;
        }).toList();
        return Result.ok(result);
    }

    @PostMapping("/getAlbumInfoListByIds")
    Result<List<AlbumInfo>> getAlbumInfoListByIds(@RequestBody List<Long> albumIdList) {
        List<AlbumInfo> albumInfoList = albumInfoService.getAlbumInfoListByIds(albumIdList);
        return Result.ok(albumInfoList);
    }

    @GetMapping("/searchAlbumBrief/{keyword}/{limit}")
    Result<List<AlbumInfo>> searchAlbumBrief(@PathVariable(value = "keyword") String keyword,
                                             @PathVariable(value = "limit") Integer limit) {
        return Result.ok(albumInfoService.searchAlbumBrief(keyword, limit));
    }

    @GetMapping("/getAlbumInfoIdList")
    Result<List<Long>> getAlbumInfoIdList() {
        List<Long> albumIdList = albumInfoService.getAlbumInfoIdList();
        return Result.ok(albumIdList);
    }

    @GetMapping("/getTrackListByCurrentTrackId/{userId}/{trackId}/{trackCount}")
    Result<List<TrackInfo>> getTrackListByCurrentTrackId(@PathVariable(value = "userId") Long userId,
                                                         @PathVariable(value = "trackId") Long trackId,
                                                         @PathVariable(value = "trackCount") Integer trackCount) {
        List<TrackInfo> trackInfoList = trackInfoService.getTrackListByCurrentTrackId(userId, trackId, trackCount);
        return Result.ok(trackInfoList);
    }

    @GetMapping("/getUnPurchasedTrackListByCurrentTrackId/{userId}/{trackId}/{trackCount}")
    Result<List<TrackInfo>> getUnPurchasedTrackListByCurrentTrackId(@PathVariable(value = "userId") Long userId,
                                                         @PathVariable(value = "trackId") Long trackId,
                                                         @PathVariable(value = "trackCount") Integer trackCount) {
        List<TrackInfo> trackInfoList = trackInfoService.getUnPurchasedTrackListByCurrentTrackId(userId, trackId, trackCount);
        return Result.ok(trackInfoList);
    }

    @GetMapping("/getTrackInfoByTrackId/{trackId}")
    Result<TrackInfo> getTrackInfoByTrackId(@PathVariable(value = "trackId") Long trackId) {
        TrackInfo trackInfo = trackInfoService.getById(trackId);
        return Result.ok(trackInfo);
    }

    @GetMapping("/getAlbumInfoByTrackId/{trackId}")
    Result<AlbumInfo> getAlbumInfoByTrackId(@PathVariable(value = "trackId") Long trackId) {
        AlbumInfo albumInfo = albumInfoService.getAlbumInfoByTrackId(trackId);
        return Result.ok(albumInfo);
    }

}
