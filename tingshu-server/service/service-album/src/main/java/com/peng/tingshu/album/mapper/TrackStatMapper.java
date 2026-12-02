package com.peng.tingshu.album.mapper;

import com.peng.tingshu.model.album.TrackStat;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.peng.tingshu.vo.album.TrackStatVo;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface TrackStatMapper extends BaseMapper<TrackStat> {

    int updateTrackNumByType(@Param("trackId") Long trackId, @Param("statType")String statType, @Param("count")Integer count);

    TrackStatVo getTrackStatVo(@Param("trackId")Long trackId);
}
