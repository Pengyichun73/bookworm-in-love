package com.peng.tingshu.album.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.peng.tingshu.model.album.TrackInfo;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.peng.tingshu.query.album.TrackInfoQuery;
import com.peng.tingshu.vo.album.AlbumTrackListVo;
import com.peng.tingshu.vo.album.TrackListVo;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface TrackInfoMapper extends BaseMapper<TrackInfo> {


    IPage<TrackListVo> findUserTrackPage(@Param("pageParam") IPage<TrackListVo> pageParam, @Param("vo") TrackInfoQuery trackInfoQuery);

    IPage<AlbumTrackListVo> getAlbumTrackListByAlbumIdFromDb(@Param("pageParam") IPage<AlbumTrackListVo> pageParam,
                                                              @Param("albumId") Long albumId,
                                                              @Param("includeRestricted") boolean includeRestricted);
}
