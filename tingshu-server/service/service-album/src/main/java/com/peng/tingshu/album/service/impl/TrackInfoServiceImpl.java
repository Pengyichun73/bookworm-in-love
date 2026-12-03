package com.peng.tingshu.album.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.peng.tingshu.album.mapper.AlbumInfoMapper;
import com.peng.tingshu.album.mapper.AlbumStatMapper;
import com.peng.tingshu.album.mapper.TrackInfoMapper;
import com.peng.tingshu.album.mapper.TrackStatMapper;
import com.peng.tingshu.album.service.TrackInfoService;
import com.peng.tingshu.album.service.ContentPermissionService;
import com.peng.tingshu.album.service.VodService;
import com.peng.tingshu.common.constant.SystemConstant;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.model.album.AlbumInfo;
import com.peng.tingshu.model.album.AlbumStat;
import com.peng.tingshu.model.album.TrackInfo;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.peng.tingshu.model.album.TrackStat;
import com.peng.tingshu.query.album.TrackInfoQuery;
import com.peng.tingshu.user.client.UserInfoFeignClient;
import com.peng.tingshu.vo.album.*;
import com.peng.tingshu.vo.user.UserInfoVo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.aop.framework.AopContext;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@SuppressWarnings({"unchecked", "rawtypes"})
public class TrackInfoServiceImpl extends ServiceImpl<TrackInfoMapper, TrackInfo> implements TrackInfoService {

	@Autowired
	private TrackInfoMapper trackInfoMapper;
	@Autowired
	private VodService vodService;
	@Autowired
	private AlbumInfoMapper albumInfoMapper;
	@Autowired
	private TrackStatMapper trackStatMapper;
	@Autowired
	private UserInfoFeignClient userInfoFeignClient;
	@Autowired
	private ContentPermissionService contentPermissionService;

	@Override
	public Map<String, Object> uploadTrack(MultipartFile file) {
		return vodService.uploadTrack(file);
	}

	@Transactional(rollbackFor = Exception.class)
	@Override
	public Long saveTrackInfo(TrackInfoVo trackInfoVo) {
		AlbumInfo parentAlbum = albumInfoMapper.selectById(trackInfoVo.getAlbumId());
		if (parentAlbum == null) { throw new GuiguException(404, "专辑不存在"); }
		contentPermissionService.requireOwnerOrAdmin(parentAlbum.getUserId());
		contentPermissionService.requireMediaOwner(trackInfoVo.getMediaFileId());
		// 获取当前类的Spring AOP代理对象
		// 通过代理对象调用方法可以确保@Transactional等AOP注解生效
		// 避免直接调用内部方法导致的事务失效问题
		TrackInfoServiceImpl proxyObject = (TrackInfoServiceImpl) AopContext.currentProxy();

		// 1.保存声音基本信息
		TrackInfo trackInfo = new TrackInfo();
		BeanUtils.copyProperties(trackInfoVo, trackInfo);
		trackInfo.setUserId(AuthContextHolder.getUserId());

		trackInfo.setStatus(SystemConstant.TRACK_STATUS_PASS);  // 声音默认审核通过

		// 1.1 处理声音的orderNum（这个声音在当前专辑中的序列号）
		LambdaQueryWrapper<TrackInfo> wrapper = new LambdaQueryWrapper<>();
		wrapper.eq(TrackInfo::getAlbumId, trackInfoVo.getAlbumId());
		wrapper.orderByDesc(TrackInfo::getOrderNum);
		wrapper.last("limit 1");
		TrackInfo trackInfo1 = trackInfoMapper.selectOne(wrapper);
		Integer orderNum = trackInfo1 == null ? 1 : trackInfo1.getOrderNum() + 1;
		trackInfo.setOrderNum(orderNum);

		// 1.2 处理声音的媒体信息
		TrackMediaInfoVo trackMediaInfoVo = vodService.getMediaInfo(trackInfoVo.getMediaFileId());
		if (trackMediaInfoVo == null) {
			throw new GuiguException(201, "该声音对应的媒体信息不存在!");
		}
		trackInfo.setMediaSize(trackMediaInfoVo.getSize());
		trackInfo.setMediaUrl(trackMediaInfoVo.getMediaUrl());
		trackInfo.setMediaType(trackMediaInfoVo.getType());
		trackInfo.setMediaDuration(new BigDecimal(trackMediaInfoVo.getDuration()));
		int insert = trackInfoMapper.insert(trackInfo);
		log.info("保存声音基本信息：{}", insert > 0 ? "success" : "fail");

		// 2.保存声音的统计信息
		Integer integer = proxyObject.saveTrackStat(trackInfo.getId());
		log.info("保存声音统计信息：{}", integer > 0 ? "success" : "fail");

		// 3.反向更新专辑的包含声音集数属性
		Long albumId = trackInfo.getAlbumId();
		AlbumInfo albumInfo = albumInfoMapper.selectById(albumId);
		if (albumInfo == null) {
			throw new GuiguException(201, "该声音对应的专辑不存在");
		}
		albumInfo.setIncludeTrackCount(albumInfo.getIncludeTrackCount() + 1);
		int i = albumInfoMapper.updateById(albumInfo);
		log.info("更新对应专辑：{}", i > 0 ? "success" : "fail");
		return trackInfo.getId();
	}

	@Override
	public IPage<TrackListVo> findUserTrackPage(IPage<TrackListVo> pageParam, TrackInfoQuery trackInfoQuery) {
		return trackInfoMapper.findUserTrackPage(pageParam, trackInfoQuery);
	}

	@Override
	public void updateTrackInfo(Long trackId, TrackInfoVo trackInfoVo) {
		// 修改声音基本信息表
		TrackInfo trackInfo = trackInfoMapper.selectById(trackId);
		if (trackInfo == null) {
			throw new GuiguException(201, "该声音不存在");
		}
		contentPermissionService.requireOwnerOrAdmin(trackInfo.getUserId());
		if (!java.util.Objects.equals(trackInfo.getAlbumId(), trackInfoVo.getAlbumId())) {
			throw new GuiguException(400, "不支持通过修改声音迁移所属专辑");
		}

		String mediaFileIdNew = trackInfoVo.getMediaFileId();
		if (StringUtils.isEmpty(mediaFileIdNew)) {
			throw new GuiguException(201, "修改的声音源信息不存在");
		}
		String mediaFileIdOld = trackInfo.getMediaFileId();

		BeanUtils.copyProperties(trackInfoVo, trackInfo);

		if (!StringUtils.isEmpty(mediaFileIdNew) && !mediaFileIdNew.equals(mediaFileIdOld)) {
			contentPermissionService.requireMediaOwner(mediaFileIdNew);
			// 修改声音的时候 重新上传了一个新声音
			TrackMediaInfoVo trackMediaInfoVo = vodService.getMediaInfo(mediaFileIdNew);
			if (trackMediaInfoVo == null) {
				throw new GuiguException(201, "上传的新声音不存在");
			}
			trackInfo.setMediaSize(trackMediaInfoVo.getSize());
			trackInfo.setMediaUrl(trackMediaInfoVo.getMediaUrl());
			trackInfo.setMediaType(trackMediaInfoVo.getType());
			trackInfo.setMediaDuration(new BigDecimal(trackMediaInfoVo.getDuration()));
		}
		trackInfoMapper.updateById(trackInfo);
	}

	@Transactional(rollbackFor = Exception.class)
	@Override
	public void removeTrackInfo(Long trackId) {
		// 修改声音基本信息表
		TrackInfo trackInfo = trackInfoMapper.selectById(trackId);
		if (trackInfo == null) {
			throw new GuiguException(201, "该声音不存在");
		}
		contentPermissionService.requireOwnerOrAdmin(trackInfo.getUserId());

		Long albumId = trackInfo.getAlbumId();
		AlbumInfo albumInfo = albumInfoMapper.selectById(albumId);
		if (albumInfo == null) {
			throw new GuiguException(201, "该专辑不存在");
		}

		// 1.更新专辑声音集数
		albumInfo.setIncludeTrackCount(albumInfo.getIncludeTrackCount() - 1);
		int i = albumInfoMapper.updateById(albumInfo);
		log.info("更新对应专辑：{}", i > 0 ? "success" : "fail");

		// 在BaseEntity父类中继承了逻辑删除（设置is_deleted字段为@TableLogic）
		// 会将物理删除改为update语句，is_deleted字段会被设置为1

		// 2.删除声音基本数据
		i = trackInfoMapper.deleteById(trackId);
		log.info("删除声音基本数据：{}", i > 0 ? "success" : "fail");

		// 3.删除声音的统计数据
		i = trackStatMapper.delete(new LambdaQueryWrapper<TrackStat>().eq(TrackStat::getTrackId, trackId));
		log.info("删除声音统计数据：{}", i > 0 ? "success" : "fail");

		// 4.删除vod中的音频文件
		vodService.removeMediaFile(trackInfo.getMediaFileId());
	}

	@Override
	public List<TrackListVo> getTrackListByIds(List<Long> trackIdList) {
		if (CollectionUtils.isEmpty(trackIdList)) {
			return Collections.emptyList();
		}
		List<TrackInfo> trackInfos = trackInfoMapper.selectBatchIds(trackIdList);
		if (CollectionUtils.isEmpty(trackInfos)) {
			return Collections.emptyList();
		}
		return trackInfos.stream().map(trackInfo -> {
			TrackListVo trackListVo = new TrackListVo();
			BeanUtils.copyProperties(trackInfo, trackListVo);
			trackListVo.setTrackId(trackInfo.getId());
			return trackListVo;
		}).collect(Collectors.toList());
	}

	@Override
	public List<TrackInfo> getTrackListByCurrentTrackId(Long userId, Long trackId, Integer trackCount) {
		List<TrackInfo> result = new ArrayList<>();

		// 1.判断声音对象
		TrackInfo trackInfo = trackInfoMapper.selectById(trackId);
		if (trackInfo == null) {
			throw new GuiguException(201, "该声音不存在");
		}

		// 2.查询该声音对应的专辑id
		Long albumId = trackInfo.getAlbumId();
		AlbumInfo albumInfo = albumInfoMapper.selectById(albumId);
		if (albumInfo == null) {
			throw new GuiguException(201, "该声音对应的专辑不存在");
		}

		// 3.判断当前买的声音是本集还是其它集
		if (trackCount == 0) {
			// 本集
			result.add(trackInfo);
		} else {
			// 其它集
			LambdaQueryWrapper<TrackInfo> wrapper = new LambdaQueryWrapper<>();
			wrapper.eq(TrackInfo::getAlbumId, albumId);
			// 添加查询条件：筛选出序列号（orderNum）大于当前声音序列号的记录
			wrapper.gt(TrackInfo::getOrderNum, trackInfo.getOrderNum());
			wrapper.last("limit " + trackCount);
			// 添加排序条件：按照序列号（orderNum）升序排序
			wrapper.orderByAsc(TrackInfo::getOrderNum);
			// 执行查询操作，从数据库中获取符合条件的 TrackInfo 记录列表，并赋值给 result 列表
			result = trackInfoMapper.selectList(wrapper);
		}
		return result;
	}

	@Override
	public List<TrackInfo> getUnPurchasedTrackListByCurrentTrackId(Long userId, Long trackId, Integer trackCount) {
		List<TrackInfo> result = new ArrayList<>();

		// 1.判断声音对象
		TrackInfo trackInfo = trackInfoMapper.selectById(trackId);
		if (trackInfo == null) {
			throw new GuiguException(201, "该声音不存在");
		}

		// 2.查询该声音对应的专辑id
		Long albumId = trackInfo.getAlbumId();
		AlbumInfo albumInfo = albumInfoMapper.selectById(albumId);
		if (albumInfo == null) {
			throw new GuiguException(201, "该声音对应的专辑不存在");
		}

		// 3.判断当前买的声音是本集还是其它集
		if (trackCount == 0) {
			// 本集
			Result<Map<Long, String>> paid = userInfoFeignClient.getUserPaidAlbumTrack(userId, albumId);
			if (paid == null || paid.getData() == null) {
				throw new GuiguException(503, "购买权限查询暂不可用");
			}
			if (!paid.getData().containsKey(trackId) && "1".equals(trackInfo.getIsOpen())
					&& trackInfo.getOrderNum() > (albumInfo.getTracksForFree() == null ? 0 : albumInfo.getTracksForFree())) {
				result.add(trackInfo);
			}
		} else {
			// 其它集
			LambdaQueryWrapper<TrackInfo> trackWrapper = new LambdaQueryWrapper<>();
			trackWrapper.eq(TrackInfo::getAlbumId, albumId);
			trackWrapper.eq(TrackInfo::getIsOpen, "1");
			trackWrapper.gt(TrackInfo::getOrderNum, albumInfo.getTracksForFree() == null ? 0 : albumInfo.getTracksForFree());
			// 添加查询条件：筛选出序列号（orderNum）大于当前声音序列号的记录
			trackWrapper.gt(TrackInfo::getOrderNum, trackInfo.getOrderNum());
			// 添加排序条件：按照序列号（orderNum）升序排序
			trackWrapper.orderByAsc(TrackInfo::getOrderNum);
			// 执行查询操作，从数据库中获取符合条件的 TrackInfo 记录列表，并赋值给 result 列表
			List<TrackInfo> trackIds = trackInfoMapper.selectList(trackWrapper);

			// 获取当前用户在此专辑购买了哪些声音
			Result<Map<Long, String>> userPaidAlbumTrack = userInfoFeignClient.getUserPaidAlbumTrack(userId, albumId);
			if (userPaidAlbumTrack == null || !Integer.valueOf(200).equals(userPaidAlbumTrack.getCode()) || userPaidAlbumTrack.getData() == null) {
				throw new GuiguException(503, "购买权限查询暂不可用");
			}
			Map<Long, String> data = userPaidAlbumTrack.getData();
			Set<Long> paidTrackIds = new HashSet<>(data.keySet());

			// 过滤掉用户购买过的声音并保证数量为trackCount
			result = trackIds.stream()
					.filter(trackInfo1 -> !paidTrackIds.contains(trackInfo1.getId()))
					.limit(trackCount)
					.toList();
		}

		return result;
	}

	/**
	 * 保存声音统计信息
	 * @param trackId
	 * @return
	 */
	@Transactional
	public Integer saveTrackStat(Long trackId) {
		ArrayList<String> trackStatus = new ArrayList<>();
		trackStatus.add(SystemConstant.TRACK_STAT_PLAY);
		trackStatus.add(SystemConstant.TRACK_STAT_COLLECT);
		trackStatus.add(SystemConstant.TRACK_STAT_PRAISE);
		trackStatus.add(SystemConstant.TRACK_STAT_COMMENT);
		try {
			for (String status : trackStatus) {
				TrackStat trackStat = new TrackStat();
				trackStat.setTrackId(trackId);
				trackStat.setStatType(status);
				trackStat.setStatNum(0);
				int result = trackStatMapper.insert(trackStat);
				if(result <= 0) {
					log.error("保存统计信息失败 - 类型: {}, trackId: {}", status, trackId);
					return 0;
				}
			}
			return 1;
		} catch (Exception e) {
			log.error("保存声音统计信息异常 - trackId: {}, 错误: {}", trackId, e.getMessage(), e);
			return 0;
		}
	}

	@Override
	public IPage<AlbumTrackListVo> findAlbumTrackPage(IPage<AlbumTrackListVo> pageParam, Long albumId) {
		IPage<AlbumTrackListVo> result = new Page<AlbumTrackListVo>();

		//1.查询该专辑
		AlbumInfo albumInfo = albumInfoMapper.selectById(albumId);
		if(albumInfo == null) {
			throw new GuiguException(201, "该专辑不存在");
		}
		if (!"1".equals(albumInfo.getIsOpen())) {
			contentPermissionService.requireOwnerOrAdmin(albumInfo.getUserId());
		}

		//2.查询该专辑下的声音列表（分页）
		pageParam = trackInfoMapper.getAlbumTrackListByAlbumIdFromDb(pageParam, albumId);

		//3.处理专辑的其他信息（免费 vip免费 付费）
		String payType = albumInfo.getPayType();
		String priceType = albumInfo.getPriceType(); // 单击/整专辑 购买
		Integer tracksForFree = albumInfo.getTracksForFree(); // 免费声音的集数
		Long userId = AuthContextHolder.getUserId();

		if ("0101".equals(payType) || albumInfo.getUserId().equals(userId)) {
			return pageParam;
		}
		if (userId != null) {
			return "0102".equals(payType)
					? dealAlbumPayTypeVip(albumId, userId, priceType, tracksForFree == null ? 0 : tracksForFree, pageParam)
					: getReallyShowAlbumTrackList(albumId, userId, priceType, tracksForFree == null ? 0 : tracksForFree, pageParam);
		}
		int freeCount = tracksForFree == null ? 0 : tracksForFree;
		pageParam.getRecords().forEach(track -> track.setIsShowPaidMark(track.getOrderNum() > freeCount));
		return pageParam;
	}

	/**
	 * 处理vip付费类型图标展示
	 *
	 * @param albumId
	 * @param userId
	 * @param priceType
	 * @param tracksForFree
	 * @param pageParam
	 * @return
	 */
	private IPage<AlbumTrackListVo> dealAlbumPayTypeVip(Long albumId, Long userId, String priceType, Integer tracksForFree, IPage<AlbumTrackListVo> pageParam) {

		// 1.判断用户id是否存在
		if (userId == null) {
			// 展示5集免费的声音返回给前端
			List<AlbumTrackListVo> albumTrackListVoList = pageParam.getRecords().stream().filter(
					albumTrackListVo -> albumTrackListVo.getOrderNum() <= 5)
					.collect(Collectors.toList());
			return pageParam.setRecords(albumTrackListVoList);
		}

		// 2.用户id存在
		Result<UserInfoVo> userInfo = userInfoFeignClient.getUserInfo(userId);
		UserInfoVo userInfoData = userInfo.getData();
		if (userInfoData == null) {
			throw new GuiguException(201, "该用户信息不存在");
		}
		Integer isVip = userInfoData.getIsVip();
		Date vipExpireTime = userInfoData.getVipExpireTime();

		// 3.判断是否是vip
		// 如果是vip 直接返回所有的声音 付费图标不用修改 默认的
		// 是vip且还没过期
		if ("1".equals(isVip + "") && vipExpireTime != null && vipExpireTime.after(new Date())) {
			return pageParam;
		} else {
			return getReallyShowAlbumTrackList(albumId, userId, priceType, tracksForFree, pageParam);
		}
	}
	/**
	 * 处理付费类型图标展示
	 *
	 * @param albumId
	 * @param userId
	 * @param priceType
	 * @param tracksForFree
	 * @param pageParam
	 * @return
	 */
	private IPage<AlbumTrackListVo> dealAlbumPayTypeNeedPay(Long albumId, Long userId, String priceType, Integer tracksForFree, IPage<AlbumTrackListVo> pageParam) {
		// 1.判断用户id是否存在
		if (userId == null) {
			// 展示5集免费的声音返回给前端
			List<AlbumTrackListVo> albumTrackListVoList = pageParam.getRecords().stream().filter(
							albumTrackListVo -> albumTrackListVo.getOrderNum() <= 5)
					.collect(Collectors.toList());
			return pageParam.setRecords(albumTrackListVoList);
		}
		// 2.用户登录了
		return getReallyShowAlbumTrackList(albumId, userId, priceType, tracksForFree, pageParam);
	}
	/**
	 * 处理单集购买、整篇专辑购买
	 *
	 * @param albumId
	 * @param userId
	 * @param priceType
	 * @param tracksForFree
	 * @param pageParam
	 * @return
	 */
	private IPage<AlbumTrackListVo> getReallyShowAlbumTrackList(Long albumId, Long userId, String priceType, Integer tracksForFree, IPage<AlbumTrackListVo> pageParam) {
		// think 如果某一集声音你购买过 那么这一集声音的付费图标就不用显示（使用默认的）  反之 如果这集声音 你没有买过且还不在免费集数之内 那么就要展示付费图标
		// 判断价格类型
		// 3.1 如果是单集购买
		if ("0201".equals(priceType)) {
			// a)查询当前用户购买过当前专辑下的哪些声音
			Result<Map<Long, String>> userPaidAlbumTrackMap = userInfoFeignClient.getUserPaidAlbumTrack(userId, albumId);
			Map<Long, String> userPaidAlbumTrackMapData = userPaidAlbumTrackMap.getData();
			if (userPaidAlbumTrackMapData == null) {
				throw new GuiguException(201, "远程查询用户微服务获取用户购买过专辑下的声音失败");
			}
			List<AlbumTrackListVo> reallyShowAlbumTrackList = pageParam.getRecords().stream().map(albumTrackListVo -> {
				if (StringUtils.isEmpty(userPaidAlbumTrackMapData.get(albumTrackListVo.getTrackId())) && albumTrackListVo.getOrderNum() > tracksForFree) {
					albumTrackListVo.setIsShowPaidMark(true);
				}
				return albumTrackListVo;
			}).collect(Collectors.toList());
			return pageParam.setRecords(reallyShowAlbumTrackList);
		} else {
			// 3.2 整专辑购买
			Result<Boolean> userPaidAlbum = userInfoFeignClient.getUserPaidAlbum(userId, albumId);
			Boolean isPaidAlbum = userPaidAlbum.getData();
			if (isPaidAlbum == null) {
				throw new GuiguException(201, "远程查询用户微服务获取用户购买过当前专辑失败");
			}
			// 买过该专辑
			if (isPaidAlbum) {
				return pageParam;
			}
			// 没有买过该专辑
			List<AlbumTrackListVo> reallyShowAlbumTrackList = pageParam.getRecords().stream().map(albumTrackListVo -> {
				if (albumTrackListVo.getOrderNum() > tracksForFree) {
					albumTrackListVo.setIsShowPaidMark(true);
				}
				return albumTrackListVo;
			}).collect(Collectors.toList());
			return pageParam.setRecords(reallyShowAlbumTrackList);
		}
	}

	@Override
	public TrackStatVo getTrackStatVo(Long trackId) {

		return trackStatMapper.getTrackStatVo(trackId);

	}

	@Override
	public List<Map<String, Object>> findUserTrackPaidList(Long currentTrackId) {
		ArrayList<Map<String, Object>> result = new ArrayList<Map<String, Object>>();

		Long userId = AuthContextHolder.getUserId();

		// 1. 查询当前声音是否存在
		TrackInfo trackInfo = trackInfoMapper.selectById(currentTrackId);
		if(trackInfo == null) {
			throw new GuiguException(201, "该声音不存在");
		}

		// 2. 查询当前专辑是否存在
		Long albumId = trackInfo.getAlbumId();
		AlbumInfo albumInfo = albumInfoMapper.selectById(albumId);
		if(albumInfo == null) {
			throw new GuiguException(201, "该专辑不存在");
		}

		// 3. 获取专辑的价格（0201单集购买价格就是单集的价格，0202整专辑购买价格就是整个专辑的价格）
		BigDecimal price = albumInfo.getPrice();

		// 4. 获得当前声音位于专辑的第几集
		Integer orderNum = trackInfo.getOrderNum();

		// 5. 查询当前声音的后50集声音出来（部分）
		LambdaQueryWrapper<TrackInfo> queryWrapper = new LambdaQueryWrapper<>();
		queryWrapper.eq(TrackInfo::getAlbumId, albumId);
		queryWrapper.gt(TrackInfo::getOrderNum, orderNum);
		queryWrapper.last("limit 50");
		queryWrapper.orderByAsc(TrackInfo::getOrderNum);
		List<TrackInfo> trackInfos = trackInfoMapper.selectList(queryWrapper);

		// 6. 将当前用户购买过的声音查询出来
		Result<Map<Long, String>> userPaidAlbumTrack = userInfoFeignClient.getUserPaidAlbumTrack(userId, albumId);
		Map<Long, String> userPaidAlbumTrackData = userPaidAlbumTrack.getData();

		// 7.将买过的声音过滤掉，留下没有买过的声音
		List<TrackInfo> reallyShowTrackList = trackInfos.stream().filter(trackInfo1 -> {
			return StringUtils.isEmpty(userPaidAlbumTrackData.get(trackInfo1.getId()));
		}).toList();

		// 8.展示要买的声音列表以及价格

		// 8.1 展示本集
		Map<String, Object> map = new HashMap<>();
		Map<String, Object> currentMap = new HashMap<>();
		currentMap.put("name", "本集");
		currentMap.put("price", price);
		currentMap.put("trackCount", 0); // 0 只是本集的标识 未来还会提交给后端用 前端不用展示。
		result.add(currentMap);

		// 8.2 展示后n（50）集，以10集为分割
		// 23集（分3块）、20集（分2块）
		int reallyShowTrackListSize = reallyShowTrackList.size();
		// 可以分成几块
		int block = reallyShowTrackListSize % 10 == 0 ? reallyShowTrackListSize / 10 : reallyShowTrackListSize / 10 + 1;

		for (int i = 1; i <= block; i++) {
			int blockSize = i * 10;
			if(blockSize > reallyShowTrackListSize) {
				// 集数已经到达最后一块
				Map<String, Object> lastMap = new HashMap<>();
				lastMap.put("name", "后" + reallyShowTrackListSize + "集");
				// 代表当前集数到往后查询到的集数总共的价格（整体价格）
				lastMap.put("price", price.multiply(new BigDecimal(reallyShowTrackListSize)));
				lastMap.put("trackCount", reallyShowTrackListSize);
				result.add(lastMap);
				break;
			} else {
				Map<String, Object> otherMap = new HashMap<>();
				otherMap.put("name", "后" + blockSize + "集");
				// 代表当前集数到往后查询到的集数总共的价格（第几块的价格）
				otherMap.put("price", price.multiply(new BigDecimal(blockSize)));
				otherMap.put("trackCount", blockSize);
				result.add(otherMap);
			}
		}

		return result;
	}
}
