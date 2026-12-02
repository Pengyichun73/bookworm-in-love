package com.peng.tingshu.album.service;

import com.peng.tingshu.model.album.BaseAttribute;
import com.peng.tingshu.model.album.BaseCategory1;
import com.baomidou.mybatisplus.extension.service.IService;
import com.peng.tingshu.model.album.BaseCategory3;
import com.peng.tingshu.model.album.BaseCategoryView;
import com.peng.tingshu.vo.category.CategoryVo;

import java.util.List;

public interface BaseCategoryService extends IService<BaseCategory1> {


    List<CategoryVo> getBaseCategoryList();

    List<BaseAttribute> findAttribute(Long category1Id);

    List<BaseCategory3> findTopBaseCategory3(Long c1Id);

    CategoryVo getBaseCategoryListByC1Id(Long c1Id);

    BaseCategoryView getAlbumCategory(Long albumId);

    List<Long> getAllCategory1Id();
}
