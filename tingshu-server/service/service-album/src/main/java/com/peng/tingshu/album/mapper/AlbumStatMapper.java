package com.peng.tingshu.album.mapper;

import com.peng.tingshu.model.album.AlbumStat;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AlbumStatMapper extends BaseMapper<AlbumStat> {

    int updateAlbumNumByType(@Param("albumId")Long albumId, @Param("albumStatPlay")String albumStatPlay, @Param("count")Integer count);

}
