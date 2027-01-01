package com.peng.tingshu.album.client;

import com.peng.tingshu.album.client.impl.AlbumInfoDegradeFeignClient;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.model.album.AlbumInfo;
import com.peng.tingshu.model.album.BaseCategory3;
import com.peng.tingshu.model.album.BaseCategoryView;
import com.peng.tingshu.model.album.TrackInfo;
import com.peng.tingshu.vo.album.AlbumStatVo;
import com.peng.tingshu.vo.album.BatchCoverQuery;
import com.peng.tingshu.vo.album.BatchCoverResult;
import com.peng.tingshu.vo.album.TrackListVo;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.List;

/**
 * <p>
 * 产品列表API接口
 * </p>
 *
 * @author qy
 */
@FeignClient(value = "service-album", fallback = AlbumInfoDegradeFeignClient.class, path = "/rpc/inner/albuminfo")
public interface AlbumInfoFeignClient {
    @GetMapping("/songs")
    Result<List<com.peng.tingshu.vo.album.PublicSongMatch>> songs(
            @org.springframework.web.bind.annotation.RequestParam("mode") String mode,
            @org.springframework.web.bind.annotation.RequestParam("term") String term,
            @org.springframework.web.bind.annotation.RequestParam("trackId") long trackId);
    @GetMapping("/songs")
    Result<List<com.peng.tingshu.vo.album.PublicSongMatch>> songsInAlbum(
            @org.springframework.web.bind.annotation.RequestParam("mode") String mode,
            @org.springframework.web.bind.annotation.RequestParam("term") String term,
            @org.springframework.web.bind.annotation.RequestParam("trackId") long trackId,
            @org.springframework.web.bind.annotation.RequestParam("albumTitle") String albumTitle);
    default Result<BatchCoverResult> batchCovers(BatchCoverQuery query) {
        return batchCovers(query, new feign.Request.Options(300, java.util.concurrent.TimeUnit.MILLISECONDS,
                1500, java.util.concurrent.TimeUnit.MILLISECONDS, false));
    }

    @PostMapping("/covers/batch")
    Result<BatchCoverResult> batchCovers(@RequestBody BatchCoverQuery query, feign.Request.Options timeout);

    @GetMapping("/knowledge/changes")
    Result<com.peng.tingshu.vo.album.KnowledgeSourcePage> knowledgeChanges(
            @org.springframework.web.bind.annotation.RequestParam("afterTime") String afterTime,
            @org.springframework.web.bind.annotation.RequestParam("afterId") long afterId,
            @org.springframework.web.bind.annotation.RequestParam(value = "upperTime", required = false) String upperTime,
            @org.springframework.web.bind.annotation.RequestParam("limit") int limit);

    @GetMapping("/knowledge/{id}")
    Result<com.peng.tingshu.vo.album.KnowledgeSourceSnapshot> knowledgeSnapshot(@PathVariable("id") Long id);

    @PostMapping("/knowledge/snapshots")
    Result<List<com.peng.tingshu.vo.album.KnowledgeSourceSnapshot>> knowledgeSnapshots(@RequestBody List<Long> ids);
    @PostMapping("/recordPurchase")
    Result<Long> recordPurchase(@RequestBody com.peng.tingshu.vo.user.UserPaidRecordVo record);

    @GetMapping("/getAlbumInfoAndAttrValue/{albumId}")
    Result<AlbumInfo> getAlbumInfoAndAttrValue(@PathVariable(value = "albumId") Long albumId);

    @GetMapping("/getAlbumCategory/{albumId}")
    Result<BaseCategoryView> getAlbumCategory(@PathVariable(value = "albumId") Long albumId);

    @GetMapping("/getAlbumStat/{albumId}")
    Result<AlbumStatVo> getAlbumStat(@PathVariable(value = "albumId") Long albumId);

    @GetMapping("/getBaseCategory3ListByC1Id/{albumId}")
    Result<List<BaseCategory3>> getBaseCategory3ListByC1Id(@PathVariable(value = "albumId") Long c1Id);

    @GetMapping("/getAllCategory1Id")
    Result<List<Long>> getAllCategory1Id();

    @PostMapping("/getTrackListByIds")
    Result<List<TrackListVo>> getTrackListByIds(@RequestBody List<Long> trackIdList);

    @GetMapping("/getTrackListByAlbumId/{albumId}")
    Result<List<TrackListVo>> getTrackListByAlbumId(@PathVariable(value = "albumId") Long albumId);

    @PostMapping("/getAlbumInfoListByIds")
    Result<List<AlbumInfo>> getAlbumInfoListByIds(@RequestBody List<Long> albumIdList);

    @GetMapping("/searchAlbumBrief/{keyword}/{limit}")
    Result<List<AlbumInfo>> searchAlbumBrief(@PathVariable(value = "keyword") String keyword,
                                             @PathVariable(value = "limit") Integer limit);

    @GetMapping("/getAlbumInfoIdList")
    Result<List<Long>> getAlbumInfoIdList();

    @GetMapping("/search/creators/{userId}/albums")
    Result<List<Long>> creatorSearchAlbumIds(@PathVariable("userId") long userId,
            @org.springframework.web.bind.annotation.RequestParam("afterId") long afterId,
            @org.springframework.web.bind.annotation.RequestParam("limit") int limit);

    @GetMapping("/getTrackListByCurrentTrackId/{userId}/{trackId}/{trackCount}")
    Result<List<TrackInfo>> getTrackListByCurrentTrackId(@PathVariable(value = "userId") Long userId,
                                                         @PathVariable(value = "trackId") Long trackId,
                                                         @PathVariable(value = "trackCount") Integer trackCount);

    @GetMapping("/getUnPurchasedTrackListByCurrentTrackId/{userId}/{trackId}/{trackCount}")
    Result<List<TrackInfo>> getUnPurchasedTrackListByCurrentTrackId(@PathVariable(value = "userId") Long userId,
                                                                    @PathVariable(value = "trackId") Long trackId,
                                                                    @PathVariable(value = "trackCount") Integer trackCount);

    @GetMapping("/getTrackInfoByTrackId/{trackId}")
    Result<TrackInfo> getTrackInfoByTrackId(@PathVariable(value = "trackId") Long trackId);


    @GetMapping("/getAlbumInfoByTrackId/{trackId}")
    Result<AlbumInfo> getAlbumInfoByTrackId(@PathVariable(value = "trackId") Long trackId);
}
