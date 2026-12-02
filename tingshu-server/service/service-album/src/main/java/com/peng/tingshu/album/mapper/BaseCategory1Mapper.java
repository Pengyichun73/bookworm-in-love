package com.peng.tingshu.album.mapper;

import com.peng.tingshu.model.album.BaseCategory1;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.peng.tingshu.vo.category.CategoryVo;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface BaseCategory1Mapper extends BaseMapper<BaseCategory1> {


    List<CategoryVo> getBaseCategoryList();
}
