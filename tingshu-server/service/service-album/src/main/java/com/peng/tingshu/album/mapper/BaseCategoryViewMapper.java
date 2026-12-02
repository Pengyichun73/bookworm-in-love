package com.peng.tingshu.album.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.peng.tingshu.model.album.BaseAttribute;
import com.peng.tingshu.model.album.BaseCategoryView;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface BaseCategoryViewMapper extends BaseMapper<BaseCategoryView> {


    BaseCategoryView getAlbumCategory(@Param("albumId") Long albumId);

}
