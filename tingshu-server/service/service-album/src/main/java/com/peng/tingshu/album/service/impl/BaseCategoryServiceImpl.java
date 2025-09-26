package com.peng.tingshu.album.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.google.common.collect.Lists;
import com.peng.tingshu.album.mapper.*;
import com.peng.tingshu.album.service.BaseCategoryService;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.model.album.*;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.peng.tingshu.vo.category.CategoryVo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Service
@SuppressWarnings({"unchecked", "rawtypes"})
public class BaseCategoryServiceImpl extends ServiceImpl<BaseCategory1Mapper, BaseCategory1> implements BaseCategoryService {

	@Autowired
	private BaseCategory1Mapper baseCategory1Mapper;

	@Autowired
	private BaseCategory2Mapper baseCategory2Mapper;

	@Autowired
	private BaseCategory3Mapper baseCategory3Mapper;

	@Autowired
	private BaseAttributeMapper baseAttributeMapper;

	@Autowired
	private BaseCategoryViewMapper baseCategoryViewMapper;

	@Override
	public List<CategoryVo> getBaseCategoryList() {
		return baseCategory1Mapper.getBaseCategoryList();
	}


	@Override
	public List<BaseAttribute> findAttribute(Long category1Id) {
		return baseAttributeMapper.findAttribute(category1Id);
	}

	@Override
	public List<BaseCategory3> findTopBaseCategory3(Long c1Id) {
		// 1.根据以及分类id 查询该以及分类的二级分类集合
		LambdaQueryWrapper<BaseCategory2> queryWrapper2 = new LambdaQueryWrapper<>();
		queryWrapper2.eq(BaseCategory2::getCategory1Id, c1Id);
		queryWrapper2.eq(BaseCategory2::getIsDeleted, 0);
		List<BaseCategory2> baseCategory2List = baseCategory2Mapper.selectList(queryWrapper2);
		if(CollectionUtils.isEmpty(baseCategory2List)){
			throw new GuiguException(201, "该一级分类下不存在二级分类集合");
		}

		// 2. 过滤\获取二级分类的id
		List<Long> baseCategory2Ids = baseCategory2List.stream().map(BaseCategory2::getId).collect(Collectors.toList());

		// 3. 查询三集分类
		LambdaQueryWrapper<BaseCategory3> queryWrapper3 = new LambdaQueryWrapper<>();
		queryWrapper3.in(BaseCategory3::getCategory2Id, baseCategory2Ids);
		queryWrapper3.eq(BaseCategory3::getIsTop, 1);
		queryWrapper3.eq(BaseCategory3::getIsDeleted, 0);
		queryWrapper3.last("limit 7");
		List<BaseCategory3> baseCategory3List = baseCategory3Mapper.selectList(queryWrapper3);
		return baseCategory3List;
	}

	@Override
	public CategoryVo getBaseCategoryListByC1Id(Long c1Id) {
		// 1. 根据一级分类id查询一级分类
		BaseCategory1 baseCategory1 = baseCategory1Mapper.selectById(c1Id);
		if(baseCategory1 == null){
			throw new GuiguException(201, "该一级分类对象不存在");
		}

		CategoryVo categoryVo1 = new CategoryVo();// 一级分类对象
		categoryVo1.setCategoryId(c1Id);
		categoryVo1.setCategoryName(baseCategory1.getName());

		// 2. 根据一级分类id查询二级分类集合
		LambdaQueryWrapper<BaseCategory2> queryWrapper2 = new LambdaQueryWrapper<>();
		queryWrapper2.eq(BaseCategory2::getCategory1Id, c1Id);
		queryWrapper2.eq(BaseCategory2::getIsDeleted, 0);
		List<BaseCategory2> baseCategory2List = baseCategory2Mapper.selectList(queryWrapper2);
		if(CollectionUtils.isEmpty(baseCategory2List)){
			throw new GuiguException(201, "该一级分类下不存在二级分类集合");
		}

		List<CategoryVo> category1Child = new ArrayList<>();
		for(BaseCategory2 baseCategory2 : baseCategory2List){
			CategoryVo categoryVo2 = new CategoryVo();// 二级分类对象
			categoryVo2.setCategoryId(baseCategory2.getId());
			categoryVo2.setCategoryName(baseCategory2.getName());

			LambdaQueryWrapper<BaseCategory3> queryWrapper3 = new LambdaQueryWrapper<>();
			queryWrapper3.eq(BaseCategory3::getCategory2Id, baseCategory2.getId());
			queryWrapper3.eq(BaseCategory3::getIsDeleted, 0);
			List<BaseCategory3> baseCategory3List = baseCategory3Mapper.selectList(queryWrapper3);
			List<CategoryVo> category2Child = new ArrayList<>();
			for(BaseCategory3 baseCategory3 : baseCategory3List){
				CategoryVo categoryVo3 = new CategoryVo();
				categoryVo3.setCategoryId(baseCategory3.getId());
				categoryVo3.setCategoryName(baseCategory3.getName());
				categoryVo3.setCategoryChild(Lists.newArrayList());
				category2Child.add(categoryVo3);
			}
			categoryVo2.setCategoryChild(category2Child);
			category1Child.add(categoryVo2);
		}
		categoryVo1.setCategoryChild(category1Child);
		return categoryVo1;
	}

	@Override
	public BaseCategoryView getAlbumCategory(Long albumId) {
		return baseCategoryViewMapper.getAlbumCategory(albumId);
	}

	@Override
	public List<Long> getAllCategory1Id() {
		List<BaseCategory1> baseCategory1s = baseCategory1Mapper.selectList(null);
		List<Long> c1Ids = baseCategory1s.stream().map(baseCategory1 -> baseCategory1.getId()).collect(Collectors.toList());
		return c1Ids;
	}
}
