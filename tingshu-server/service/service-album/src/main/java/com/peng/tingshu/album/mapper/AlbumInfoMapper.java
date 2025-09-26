package com.peng.tingshu.album.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.model.album.AlbumInfo;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.peng.tingshu.query.album.AlbumInfoQuery;
import com.peng.tingshu.vo.album.AlbumListVo;
import com.peng.tingshu.vo.album.AlbumStatVo;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AlbumInfoMapper extends BaseMapper<AlbumInfo> {

    IPage<AlbumListVo> findUserAlbumPage(@Param("pageParam") IPage<AlbumListVo> pageParam, @Param("vo") AlbumInfoQuery albumInfoQuery);

    AlbumStatVo getAlbumStat(Long albumId);
}
