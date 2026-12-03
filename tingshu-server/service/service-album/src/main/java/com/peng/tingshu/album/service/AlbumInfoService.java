package com.peng.tingshu.album.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.model.album.AlbumInfo;
import com.baomidou.mybatisplus.extension.service.IService;
import com.peng.tingshu.query.album.AlbumInfoQuery;
import com.peng.tingshu.vo.album.AlbumInfoVo;
import com.peng.tingshu.vo.album.AlbumListVo;
import com.peng.tingshu.vo.album.AlbumStatVo;

import java.util.List;

public interface AlbumInfoService extends IService<AlbumInfo> {


    Long saveAlbumInfo(AlbumInfoVo albumInfoVo);

    IPage<AlbumListVo> findUserAlbumPage(IPage<AlbumListVo> pageParam, AlbumInfoQuery albumInfoQuery);

    AlbumInfo getAlbumInfo(Long albumId);

    void updateAlbumInfo(Long albumId, AlbumInfoVo albumInfoVo);

    List<AlbumInfo> findUserAllAlbumList(Long userId);

    AlbumStatVo getAlbumStat(Long albumId);

    List<Long> getAlbumInfoIdList();

    List<AlbumInfo> getAlbumInfoListByIds(List<Long> albumIdList);

    List<AlbumInfo> searchAlbumBrief(String keyword, Integer limit);

    AlbumInfo getAlbumInfoByTrackId(Long trackId);

    void removeAlbumInfo(Long albumId);
}
