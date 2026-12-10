package com.peng.tingshu.album.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.peng.tingshu.album.mapper.AlbumAttributeValueMapper;
import com.peng.tingshu.album.mapper.AlbumInfoMapper;
import com.peng.tingshu.album.mapper.AlbumStatMapper;
import com.peng.tingshu.album.mapper.TrackInfoMapper;
import com.peng.tingshu.album.service.AlbumAttributeValueService;
import com.peng.tingshu.album.service.AlbumInfoService;
import com.peng.tingshu.album.service.ContentPermissionService;
import com.peng.tingshu.album.service.TrackInfoService;
import com.peng.tingshu.common.constant.SystemConstant;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.rabbit.constant.MqConst;
import com.peng.tingshu.common.rabbit.service.RabbitService;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.model.album.AlbumAttributeValue;
import com.peng.tingshu.model.album.AlbumInfo;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.peng.tingshu.model.album.AlbumStat;
import com.peng.tingshu.model.album.TrackInfo;
import com.peng.tingshu.model.base.BaseEntity;
import com.peng.tingshu.query.album.AlbumInfoQuery;
import com.peng.tingshu.vo.album.AlbumAttributeValueVo;
import com.peng.tingshu.vo.album.AlbumInfoVo;
import com.peng.tingshu.vo.album.AlbumListVo;
import com.peng.tingshu.vo.album.AlbumStatVo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;


@Slf4j
@Service
@SuppressWarnings({"unchecked", "rawtypes"})
public class AlbumInfoServiceImpl extends ServiceImpl<AlbumInfoMapper, AlbumInfo> implements AlbumInfoService {
	@Autowired
	private com.peng.tingshu.album.service.CoverCacheInvalidation coverCache;
	@Autowired
	private com.peng.tingshu.album.service.ContentVisualService visuals;


	@Autowired
	private AlbumInfoMapper albumInfoMapper;
	@Autowired
	private AlbumAttributeValueMapper albumAttributeValueMapper;
	@Autowired
	private AlbumStatMapper albumStatMapper;
	@Autowired
	private AlbumAttributeValueService albumAttributeValueService;
	@Autowired
	private TrackInfoMapper trackInfoMapper;
	@Autowired
	private RabbitService rabbitService;

	@Autowired
	private ContentPermissionService contentPermissionService;
	@Autowired
	private com.peng.tingshu.album.service.KnowledgeOutbox knowledgeOutbox;
	@Override
	@Transactional(rollbackFor = Exception.class)
	public Long saveAlbumInfo(AlbumInfoVo albumInfoVo) {
		validatePricing(albumInfoVo);
		//1.保存专辑的基本信息
		//入库 tingshu_album(ablum_info 和 album_attribute_value)
		Long userId = AuthContextHolder.getUserId();

		AlbumInfo albumInfo = new AlbumInfo();
		BeanUtils.copyProperties(albumInfoVo, albumInfo);
		visuals.prepare(albumInfo);
		albumInfo.setUserId(userId);
		albumInfo.setIncludeTrackCount(0);
		albumInfo.setStatus(SystemConstant.ALBUM_STATUS_PASS);//默认审核通过

		//获取是否为付费内容 0101免费 0102vip免费 0103付费
		String payType = albumInfoVo.getPayType();
		if(!SystemConstant.ALBUM_PAY_TYPE_FREE.equals(payType)) {
			//默认设置这个专辑可试听5集
			albumInfo.setTracksForFree(albumInfoVo.getTracksForFree() == null ? 5 : Math.max(0, albumInfoVo.getTracksForFree()));
		}

		int insert = albumInfoMapper.insert(albumInfo);
		log.info("保存专辑基本信息:{}", insert > 0 ? "成功":"失败");

		//2.保存专辑的标签信息
		List<AlbumAttributeValueVo> albumAttributeValueVoList = albumInfoVo.getAlbumAttributeValueVoList();
		if(!CollectionUtils.isEmpty(albumAttributeValueVoList)) {

			//遍历集合
            for (AlbumAttributeValueVo albumAttributeValueVo : albumAttributeValueVoList) {
                AlbumAttributeValue albumAttributeValue = new AlbumAttributeValue();
                BeanUtils.copyProperties(albumAttributeValueVo, albumAttributeValue);
                albumAttributeValue.setAlbumId(albumInfo.getId());
                insert = albumAttributeValueMapper.insert(albumAttributeValue);
                log.info("保存专辑标签信息:{}", insert > 0 ? "成功" : "失败");
            }
		}

		//3.初始化专辑的统计表alum_stat

		ArrayList<String> albumStatList = new ArrayList<>();
		albumStatList.add(SystemConstant.ALBUM_STAT_PLAY);
		albumStatList.add(SystemConstant.ALBUM_STAT_SUBSCRIBE);
		albumStatList.add(SystemConstant.ALBUM_STAT_BROWSE);
		albumStatList.add(SystemConstant.ALBUM_STAT_COMMENT);
        for (String s : albumStatList) {
			//细节：mybatis每次只有为new的新类提供一个唯一的id，所以不能将放在for外面（不然每次添加，id会重复自增长也没用）
			AlbumStat albumStat = new AlbumStat();
			albumStat.setAlbumId(albumInfo.getId());
			albumStat.setStatNum(0);
            albumStat.setStatType(s);
            insert = albumStatMapper.insert(albumStat);
            log.info("初始化专辑统计表{}:{}", s, insert > 0 ? "成功" : "失败");
        }

		// 将专辑同步到ES中（同步rpc、异步消息队列）
		String isOpen = albumInfoVo.getIsOpen();
		if ("1".equals(isOpen)) {
			rabbitService.sendMessage(MqConst.EXCHANGE_ALBUM, MqConst.ROUTING_ALBUM_UPPER, albumInfo.getId().toString());
			log.info("专辑微服务发送消息到专辑上架队列成功");
		}
		knowledgeOutbox.enqueue(albumInfo.getId());
		coverCache.album(albumInfo.getId());
		return albumInfo.getId();
	}

	@Override
	public IPage<AlbumListVo> findUserAlbumPage(IPage<AlbumListVo> pageParam, AlbumInfoQuery albumInfoQuery) {
		return albumInfoMapper.findUserAlbumPage(pageParam, albumInfoQuery);
	}

	@Override
	public AlbumInfo getAlbumInfo(Long albumId) {

		// 1.根据专辑id查询专辑基本信息
		AlbumInfo albumInfo = albumInfoMapper.selectById(albumId);
		if (albumInfo == null) {
			throw new GuiguException(201, "该专辑不存在");
		}

		// 2.查询专辑的标签信息（属性id和属性值id）
		List<AlbumAttributeValue> attributeValues = albumAttributeValueMapper.selectList(new LambdaQueryWrapper<AlbumAttributeValue>().eq(AlbumAttributeValue::getAlbumId, albumId));

		albumInfo.setAlbumAttributeValueVoList(attributeValues);

		return albumInfo;
	}

	private void validatePricing(AlbumInfoVo request) {
		com.peng.tingshu.common.util.HeroBackground.validate(request.getHeroBgUrl(), request.getHeroBgType());
		if (request.getPayType() == null || !List.of("0101", "0102", "0103").contains(request.getPayType())) {
			throw new GuiguException(400, "收听方式无效");
		}
		if (request.getTracksForFree() != null && request.getTracksForFree() < 0) {
			throw new GuiguException(400, "试听集数不能为负数");
		}
		if (!"0101".equals(request.getPayType())) {
			if (request.getPriceType() == null || !List.of("0201", "0202").contains(request.getPriceType())
					|| request.getPrice() == null || request.getPrice().signum() <= 0 || request.getPrice().scale() > 2
					|| request.getPrice().compareTo(new BigDecimal("9999.99")) > 0) {
				throw new GuiguException(400, "付费内容价格或计价方式无效");
			}
			for (BigDecimal discount : java.util.Arrays.asList(request.getDiscount(), request.getVipDiscount())) {
				if (discount != null && discount.compareTo(BigDecimal.valueOf(-1)) != 0
						&& (discount.compareTo(new BigDecimal("0.1")) < 0 || discount.compareTo(BigDecimal.TEN) > 0)) {
					throw new GuiguException(400, "折扣范围无效");
				}
			}
		}
	}

	@Transactional(rollbackFor = Exception.class)
	@Override
	public void updateAlbumInfo(Long albumId, AlbumInfoVo albumInfoVo) {
		validatePricing(albumInfoVo);
		AlbumInfo ownedAlbum = albumInfoMapper.selectById(albumId);
		if (ownedAlbum == null) { throw new GuiguException(404, "专辑不存在"); }
		contentPermissionService.requireOwnerOrAdmin(ownedAlbum.getUserId());

		// 方案一：先删除缓存 在更新数据库 在cdc中异步再次删除缓存+消息队列重试机制

//        String cacheKey = RedisConstant.CACHE_INFO_PREFIX + albumId;
//        redisTemplate.delete(cacheKey);

		// 1.修改专辑的基本信息
		// 1.1. 根据专辑id查询专辑的旧数据
		AlbumInfo albumInfo = albumInfoMapper.selectById(albumId);
		if (albumInfo == null) {
			throw new GuiguException(201, "该专辑不存在");
		}

		String previousHeroUrl = albumInfo.getHeroBgUrl();
		String previousHeroType = albumInfo.getHeroBgType();
		BeanUtils.copyProperties(albumInfoVo, albumInfo);
		if (!java.util.Objects.equals(ownedAlbum.getCoverUrl(), albumInfo.getCoverUrl())
				|| albumInfo.getThemeColor() == null || albumInfo.getStickyColor() == null) visuals.prepare(albumInfo);
		if (!albumInfoVo.isHeroBackgroundSpecified()) {
			albumInfo.setHeroBgUrl(previousHeroUrl);
			albumInfo.setHeroBgType(previousHeroType);
		}

		if (SystemConstant.ALBUM_PAY_TYPE_FREE.equals(albumInfoVo.getPayType())) {

			albumInfo.setPrice(new BigDecimal("0.00"));
			albumInfo.setVipDiscount(new BigDecimal("-1.00"));
			albumInfo.setDiscount(new BigDecimal("-1.00"));
			albumInfo.setTracksForFree(0);
		} else {
			albumInfo.setTracksForFree(albumInfoVo.getTracksForFree() == null ? 5 : albumInfoVo.getTracksForFree());
		}
		int i = albumInfoMapper.updateById(albumInfo);
		coverCache.album(albumId);
		if (albumInfoVo.isHeroBackgroundSpecified() && albumInfoVo.getHeroBgUrl() == null) {
			albumInfoMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<AlbumInfo>()
					.eq(AlbumInfo::getId, albumId).set(AlbumInfo::getHeroBgUrl, null).set(AlbumInfo::getHeroBgType, null));
		}
		log.info("修改专辑的基本信息{}", i > 0 ? "success" : "fail");

		// 2.专辑的标签信息
		// 2.1 删除该专辑的老标签信息
		LambdaQueryWrapper<AlbumAttributeValue> wrapper = new LambdaQueryWrapper<>();
		wrapper.eq(AlbumAttributeValue::getAlbumId, albumId);
		int delete = albumAttributeValueMapper.delete(wrapper);
		log.info("删除专辑的旧标签数据：{}", delete > 0 ? "success" : "fail");

		// 2.2 查询该专辑的新标签信息
		List<AlbumAttributeValueVo> requestedAttributes = albumInfoVo.getAlbumAttributeValueVoList() == null
				? List.of() : albumInfoVo.getAlbumAttributeValueVoList();
		List<AlbumAttributeValue> attributeValues = requestedAttributes.stream().map(albumAttributeValueVo -> {
			AlbumAttributeValue albumAttributeValue = new AlbumAttributeValue();
			albumAttributeValue.setAlbumId(albumId);
			albumAttributeValue.setAttributeId(albumAttributeValueVo.getAttributeId());
			albumAttributeValue.setValueId(albumAttributeValueVo.getValueId());

			return albumAttributeValue;

		}).collect(Collectors.toList());


		if (!CollectionUtils.isEmpty(attributeValues)) {
			boolean b = albumAttributeValueService.saveBatch(attributeValues);
			log.info("保存专辑标签信息：{}", b ? "success" : "fail");
		}

		// 专辑是否公开（要不要同步到es中在首页展示）
		String isOpen = albumInfoVo.getIsOpen();

		if ("1".equals(isOpen)) {
			rabbitService.sendMessage(MqConst.EXCHANGE_ALBUM, MqConst.ROUTING_ALBUM_UPPER, albumInfo.getId().toString());
			log.info("专辑微服务发送消息到专辑上架队列成功");
		} else {
			rabbitService.sendMessage(MqConst.EXCHANGE_ALBUM, MqConst.ROUTING_ALBUM_LOWER, albumInfo.getId().toString());
			log.info("专辑微服务发送消息到专辑下架队列成功");
		}

		knowledgeOutbox.enqueue(albumId);
		// 方案二 先更新数据库  在cdc中删除缓存+消息队列重试机制 --选择的方案

	}

	@Transactional(rollbackFor = Exception.class)
	@Override
	public void removeAlbumInfo(Long albumId) {
		AlbumInfo ownedAlbum = albumInfoMapper.selectById(albumId);
		if (ownedAlbum == null) { throw new GuiguException(404, "专辑不存在"); }
		contentPermissionService.requireOwnerOrAdmin(ownedAlbum.getUserId());
		// 1.删除专辑的基本信息
		// 查询专辑下是否有声音
		Long count = trackInfoMapper.selectCount(new LambdaQueryWrapper<TrackInfo>().eq(TrackInfo::getAlbumId, albumId));
		if(count > 0) {
			throw new  GuiguException(201, "该专辑下有声音，不能删除");
		} else {
			int i = albumInfoMapper.deleteById(albumId);
			coverCache.album(albumId);
			log.info("删除专辑的基本信息：{}", i > 0? "success" : "fail");
		}
		// 2.删除专辑的标签信息
		int delete = albumAttributeValueMapper.delete(new LambdaQueryWrapper<AlbumAttributeValue>().eq(AlbumAttributeValue::getAlbumId, albumId));
		log.info("删除专辑的标签信息：{}", delete > 0? "success" : "fail");

		// 3.专辑的统计信息
		int delete1 = albumStatMapper.delete(new LambdaQueryWrapper<AlbumStat>().eq(AlbumStat::getAlbumId, albumId));
		log.info("删除专辑的统计信息：{}", delete1 > 0? "success" : "fail");

		// 4.将专辑从es中删除
		rabbitService.sendMessage(MqConst.EXCHANGE_ALBUM, MqConst.ROUTING_ALBUM_LOWER, albumId.toString());
		log.info("专辑微服务发送下架专辑消息到专辑上架队列成功");
		knowledgeOutbox.enqueue(albumId);
	}

	@Override
	public List<AlbumInfo> findUserAllAlbumList(Long userId) {
		return albumInfoMapper.selectList(new LambdaQueryWrapper<AlbumInfo>().eq(AlbumInfo::getUserId, userId));
	}

	@Override
	public AlbumStatVo getAlbumStat(Long albumId) {
		return albumInfoMapper.getAlbumStat(albumId);
	}

	@Override
	public List<Long> getAlbumInfoIdList() {
		List<AlbumInfo> albumInfos = albumInfoMapper.selectList(null);
		return albumInfos.stream().map(BaseEntity::getId).collect(Collectors.toList());
	}

	@Override
	public List<AlbumInfo> getAlbumInfoListByIds(List<Long> albumIdList) {
		if (CollectionUtils.isEmpty(albumIdList)) {
			return Collections.emptyList();
		}
		return albumInfoMapper.selectBatchIds(albumIdList);
	}

	@Override
	public List<AlbumInfo> searchAlbumBrief(String keyword, Integer limit) {
		if (!org.springframework.util.StringUtils.hasText(keyword)) {
			return Collections.emptyList();
		}
		int size = limit == null || limit <= 0 ? 5 : Math.min(limit, 20);
		return albumInfoMapper.selectList(new LambdaQueryWrapper<AlbumInfo>()
				.like(AlbumInfo::getAlbumTitle, keyword)
				.eq(AlbumInfo::getIsOpen, "1")
				.eq(AlbumInfo::getStatus, "0301")
				.orderByDesc(AlbumInfo::getCreateTime)
				.last("limit " + size));
	}

	@Override
	public AlbumInfo getAlbumInfoByTrackId(Long trackId) {
		TrackInfo trackInfo = trackInfoMapper.selectById(trackId);
		if (trackInfo == null) {
			throw new GuiguException(201, "该声音不存在");
		}
		AlbumInfo albumInfo = albumInfoMapper.selectById(trackInfo.getAlbumId());
		if (albumInfo == null) {
			throw new GuiguException(201, "该专辑不存在");
		}
		return albumInfo;
	}

}
