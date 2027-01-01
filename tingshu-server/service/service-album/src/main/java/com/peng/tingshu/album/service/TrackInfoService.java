package com.peng.tingshu.album.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.peng.tingshu.model.album.TrackInfo;
import com.baomidou.mybatisplus.extension.service.IService;
import com.peng.tingshu.query.album.TrackInfoQuery;
import com.peng.tingshu.vo.album.AlbumTrackListVo;
import com.peng.tingshu.vo.album.TrackInfoVo;
import com.peng.tingshu.vo.album.TrackListVo;
import com.peng.tingshu.vo.album.TrackStatVo;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

public interface TrackInfoService extends IService<TrackInfo> {

    Map<String, Object> uploadTrack(MultipartFile file, String requestId);

    Long saveTrackInfo(TrackInfoVo trackInfoVo);

    IPage<TrackListVo> findUserTrackPage(IPage<TrackListVo> pageParam, TrackInfoQuery trackInfoQuery);

    void updateTrackInfo(Long trackId, TrackInfoVo trackInfoVo);

    void updateCanvas(Long trackId, TrackInfoVo trackInfoVo);

    void removeTrackInfo(Long trackId);

    List<TrackListVo> getTrackListByIds(List<Long> trackIdList);

    List<TrackInfo> getTrackListByCurrentTrackId(Long userId, Long trackId, Integer trackCount);

    List<TrackInfo> getUnPurchasedTrackListByCurrentTrackId(Long userId, Long trackId, Integer trackCount);

    IPage<AlbumTrackListVo> findAlbumTrackPage(IPage<AlbumTrackListVo> pageParam, Long albumId);

    TrackStatVo getTrackStatVo(Long trackId);

    List<Map<String, Object>> findUserTrackPaidList(Long currentTrackId);
}
