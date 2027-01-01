package com.peng.tingshu.album.client.impl;


import com.peng.tingshu.album.client.AlbumInfoFeignClient;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.model.album.AlbumInfo;
import com.peng.tingshu.model.album.BaseCategory3;
import com.peng.tingshu.model.album.BaseCategoryView;
import com.peng.tingshu.model.album.TrackInfo;
import com.peng.tingshu.vo.album.AlbumStatVo;
import com.peng.tingshu.vo.album.BatchCoverQuery;
import com.peng.tingshu.vo.album.BatchCoverResult;
import com.peng.tingshu.vo.album.TrackListVo;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class AlbumInfoDegradeFeignClient implements AlbumInfoFeignClient {
    @Override
    public Result<List<Long>> creatorSearchAlbumIds(long userId, long afterId, int limit) {
        return Result.fail();
    }

    @Override
    public Result<List<com.peng.tingshu.vo.album.PublicSongMatch>> songs(String mode, String term, long trackId) {
        return Result.fail();
    }
    @Override
    public Result<List<com.peng.tingshu.vo.album.PublicSongMatch>> songsInAlbum(String mode, String term, long trackId, String albumTitle) {
        return Result.fail();
    }
    @Override
    public Result<BatchCoverResult> batchCovers(BatchCoverQuery query, feign.Request.Options timeout) {
        return Result.fail();
    }

    @Override
    public Result<com.peng.tingshu.vo.album.KnowledgeSourcePage> knowledgeChanges(String afterTime, long afterId, String upperTime, int limit) {
        return Result.fail();
    }

    @Override
    public Result<com.peng.tingshu.vo.album.KnowledgeSourceSnapshot> knowledgeSnapshot(Long id) {
        return Result.fail();
    }

    @Override
    public Result<List<com.peng.tingshu.vo.album.KnowledgeSourceSnapshot>> knowledgeSnapshots(List<Long> ids) {
        return Result.fail();
    }
    @Override
    public Result<Long> recordPurchase(com.peng.tingshu.vo.user.UserPaidRecordVo record) {
        return Result.fail();
    }

    @Override
    public Result<AlbumInfo> getAlbumInfoAndAttrValue(Long albumId) {
        // TODO 降级逻辑
        return Result.fail();

    }

    @Override
    public Result<BaseCategoryView> getAlbumCategory(Long albumId) {
        // TODO 降级逻辑
        return Result.fail();
    }

    @Override
    public Result<AlbumStatVo> getAlbumStat(Long albumId) {
        // TODO 降级逻辑
        return Result.fail();
    }

    @Override
    public Result<List<BaseCategory3>> getBaseCategory3ListByC1Id(Long c1Id) {
        // TODO 降级逻辑
        return Result.fail();
    }

    @Override
    public Result<List<Long>> getAllCategory1Id() {
        return Result.fail();
    }

    @Override
    public Result<List<TrackListVo>> getTrackListByIds(List<Long> trackIdList) {
        return Result.fail();
    }

    @Override
    public Result<List<TrackListVo>> getTrackListByAlbumId(Long albumId) {
        return Result.fail();
    }

    @Override
    public Result<List<AlbumInfo>> getAlbumInfoListByIds(List<Long> albumIdList) {
        return Result.fail();
    }

    @Override
    public Result<List<AlbumInfo>> searchAlbumBrief(String keyword, Integer limit) {
        return Result.fail();
    }

    @Override
    public Result<List<Long>> getAlbumInfoIdList() {
        return Result.fail();
    }

    @Override
    public Result<List<TrackInfo>> getTrackListByCurrentTrackId(Long userId, Long trackId, Integer trackCount) {
        return Result.fail();
    }

    @Override
    public Result<List<TrackInfo>> getUnPurchasedTrackListByCurrentTrackId(Long userId, Long trackId, Integer trackCount) {
        return Result.fail();
    }

    @Override
    public Result<TrackInfo> getTrackInfoByTrackId(Long trackId) {
        return Result.fail();
    }

    @Override
    public Result<AlbumInfo> getAlbumInfoByTrackId(Long trackId) {
        return Result.fail();
    }
}
