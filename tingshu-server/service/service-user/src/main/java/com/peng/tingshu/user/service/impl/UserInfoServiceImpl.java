package com.peng.tingshu.user.service.impl;

import cn.binarywang.wx.miniapp.api.WxMaService;
import cn.binarywang.wx.miniapp.api.WxMaUserService;
import cn.binarywang.wx.miniapp.bean.WxMaJscode2SessionResult;
import com.alibaba.fastjson.JSONObject;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.peng.tingshu.album.client.AlbumInfoFeignClient;
import com.peng.tingshu.common.constant.PublicConstant;
import com.peng.tingshu.common.constant.RedisConstant;
import com.peng.tingshu.common.constant.SystemConstant;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.rabbit.constant.MqConst;
import com.peng.tingshu.common.rabbit.service.RabbitService;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.common.util.MongoUtil;
import com.peng.tingshu.model.user.UserCollect;
import com.peng.tingshu.model.user.UserInfo;
import com.peng.tingshu.model.user.UserPaidAlbum;
import com.peng.tingshu.model.user.UserPaidTrack;
import com.peng.tingshu.model.user.UserSubscribe;
import com.peng.tingshu.user.mapper.UserInfoMapper;
import com.peng.tingshu.user.mapper.UserPaidAlbumMapper;
import com.peng.tingshu.user.mapper.UserPaidTrackMapper;
import com.peng.tingshu.user.service.UserInfoService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.peng.tingshu.model.album.AlbumInfo;
import com.peng.tingshu.vo.album.TrackListVo;
import com.peng.tingshu.vo.album.TrackStatMqVo;
import com.peng.tingshu.vo.user.UserCollectVo;
import com.peng.tingshu.vo.user.UserInfoVo;
import com.peng.tingshu.vo.user.UserSubscribeVo;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import me.chanjar.weixin.common.error.WxErrorException;
import org.bson.types.ObjectId;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.jwt.Jwt;
import org.springframework.security.jwt.JwtHelper;
import org.springframework.security.jwt.crypto.sign.RsaVerifier;
import org.springframework.security.jwt.crypto.sign.Signer;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import javax.sound.midi.Track;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Slf4j
@Service
@SuppressWarnings({"unchecked", "rawtypes"})
public class UserInfoServiceImpl extends ServiceImpl<UserInfoMapper, UserInfo> implements UserInfoService {

	@Autowired
	private UserInfoMapper userInfoMapper;
	@Autowired
	private WxMaService wxMaService;
	@Autowired
	private Signer rasSigner;
	@Autowired
	private StringRedisTemplate redisTemplate;
	@Autowired
	private MongoTemplate mongoTemplate;
	@Autowired
	private RabbitService rabbitService;
	@Autowired
	private UserPaidTrackMapper userPaidTrackMapper;
	@Autowired
	private UserPaidAlbumMapper userPaidAlbumMapper;
	@Autowired
	private AlbumInfoFeignClient albumInfoFeignClient;

	@Override
	public Map<String, Object> wxLogin(String code) {

		Map<String, Object> map = new HashMap<String, Object>();

		String openid = "";
		// 1.判断code码是否存在
		if (StringUtils.isEmpty(code)) {
			throw new GuiguException(201, "code不存在");
		}

		// 2.调用微信服务端
		WxMaUserService userService = wxMaService.getUserService();
		WxMaJscode2SessionResult sessionInfo = null;
		try {
			sessionInfo = userService.getSessionInfo(code);
			openid = sessionInfo.getOpenid();
		} catch (WxErrorException e) {
			log.error("调用微信服务端失败", e);
			throw new GuiguException(201, "调用微信服务端失败");
		}

		String refreshTokenKey = RedisConstant.USER_LOGIN_REFRESH_KEY_PREFIX + openid;
		String jsonWebTokenFromRedis = redisTemplate.opsForValue().get(refreshTokenKey);
		if (!StringUtils.isEmpty(jsonWebTokenFromRedis)) {
			Map<String, Object> map1 = new HashMap<>();
			map1.put("token", jsonWebTokenFromRedis);
			return map1;
		}

		// 3.根据openId查询用户信息
		LambdaQueryWrapper<UserInfo> queryWrapper = new LambdaQueryWrapper<>();
		queryWrapper.eq(UserInfo::getWxOpenId, openid);
		UserInfo userInfo = userInfoMapper.selectOne(queryWrapper);
		if (userInfo == null) {
			// 1.像user_info表中插入用户（注册用户信息）
			userInfo = new UserInfo();
			userInfo.setWxOpenId(openid);
			userInfo.setNickname(System.currentTimeMillis() + "-【love】-" + UUID.randomUUID().toString().substring(0, 4).replace("-", ""));  // 昵称
			userInfo.setAvatarUrl("https://oss.aliyuncs.com/aliyun_id_photo_bucket/default_handsome.jpg");
			userInfo.setIsVip(0);  // 不是vip
			userInfo.setVipExpireTime(new Date());
			int insert = userInfoMapper.insert(userInfo);
			log.info("注册用户：{}", insert > 0 ? "success" : "fail");
			//  像tingshu_account库中的user_account表中插入用户账户（初始化用户账户余额）
			/**
			 * param1: 交换机
			 * param2: 路由键
			 * param3: 消息内容
			 */
			rabbitService.sendMessage(MqConst.EXCHANGE_USER, MqConst.ROUTING_USER_REGISTER, userInfo.getId().toString());
			log.info("用户微服务发送初始化用户账户余额消息：{}成功", userInfo.getId());

		}


		// 4.得到jsonWebToken
		String token = getJsonWebToken(openid, userInfo.getId());
		//存放在服务端的内存中（Session）  MySQL(一个微服务 各个微服务都能取到 比较的时候比较慢)   Redis（一个微服务 各个微服务都能取到  比较时候比较快）


		// Redis常用数据类型有五种（String  List  Set  Zset   Hash(Map)）
		// 5. 将jsonWebToken存放到Redis中
		String accessTokenKey = RedisConstant.USER_LOGIN_KEY_PREFIX + openid;

		// 给用户登录的信息设置一个过期时间
		// 长 短
		// 短：频繁登录   优点：安全一些（攻击的时间窗口较小）
		// 长：不用频繁登录 缺点：不太安全（攻击的时间窗口较大）
		// 引入一个token (1.为了提高用户的体验  2.安全)
		// 双token机制 accessToken(时间短：一般在分钟或者小时级别) 和RefreshToken （时间长：在天或者月）

//        redisTemplate.opsForValue().set(accessTokenKey, token, 10, TimeUnit.MINUTES);   // 短一点（线上）
		redisTemplate.opsForValue().set(accessTokenKey, token, 20, TimeUnit.DAYS);   //测试环境
		redisTemplate.opsForValue().set(refreshTokenKey, token, 180, TimeUnit.DAYS); // 长一点
		org.slf4j.MDC.put("userId", userInfo.getId().toString());

		// 6.返回
		map.put("token", token); // token值
		return map;
	}

	// RSA:非对称加密的方式（公钥：（加密和验签）和私钥（加签：防止数据被篡改）） 对称加密（一把钥匙）
	// 加密：将数据转换为密文
	// 加签：防止数据被篡改

	//RSA 非对称加密算法
	private String getJsonWebToken(String openId, Long userId) {
		// 定义一个载荷
		JSONObject jsonObject = new JSONObject();
		jsonObject.put("id", userId);
		jsonObject.put("openId", openId);
		Jwt jwt = JwtHelper.encode(JSONObject.toJSONString(jsonObject), rasSigner);
		String encoded = jwt.getEncoded();
		return encoded;
	}

	@Override
	public Map<String, Object> getNewAccessToken() {
		HashMap<String, Object> result = new HashMap<>();

		ServletRequestAttributes requestAttributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
		// 1.2 获取请求对象
		HttpServletRequest request = requestAttributes.getRequest();
		// 1.3 获取请求对象的请求头
		String token = request.getHeader("token");
		if (StringUtils.isEmpty(token)) {
			throw new GuiguException(201, "之前没有登录过");
		}

		// 2.校验jsonWebToken是否被篡改了。
		Jwt jwt = JwtHelper.decodeAndVerify(token, new RsaVerifier(PublicConstant.PUBLIC_KEY));
		String claims = jwt.getClaims();
		Map map = JSONObject.parseObject(claims, Map.class);
		Object userId = map.get("id");
		Object openId = map.get("openId");


		String refreshTokenKey = RedisConstant.USER_LOGIN_REFRESH_KEY_PREFIX + openId;
		String accessTokenKey = RedisConstant.USER_LOGIN_KEY_PREFIX + openId;


		// 1.从Redis中获取RefreshToken
		String refreshToken = redisTemplate.opsForValue().get(refreshTokenKey);
		if (!StringUtils.isEmpty(refreshToken)) {
			String jsonWebToken = getJsonWebToken(String.valueOf(openId.toString()), Long.parseLong(userId.toString()));
			redisTemplate.opsForValue().set(accessTokenKey, jsonWebToken, 20, TimeUnit.DAYS);   //测试环境
			redisTemplate.opsForValue().set(refreshTokenKey, jsonWebToken, 180, TimeUnit.DAYS); // 长一点
			result.put("token", jsonWebToken);
			return result;

		} else {
			// 登录不成功需要去登录
			result.put("1", "v");
		}

		return result;
	}

	@Override
	public boolean updateUser(UserInfoVo userInfoVo) {
		// 1.查询用户信息 通过自定义的内存管理获取用户id
		Long userId = AuthContextHolder.getUserId();

		UserInfo userInfo = userInfoMapper.selectById(userId);
		if(userInfo == null){
			throw new GuiguException(201, "用户不存在");
		}
		// 2.修改用户信息
		userInfo.setNickname(userInfoVo.getNickname());
		userInfo.setAvatarUrl(userInfoVo.getAvatarUrl());
		int update = userInfoMapper.updateById(userInfo);
		return update > 0;
	}

	@Override
	public UserInfoVo getUserInfo(Long userId) {
		UserInfo userInfo = userInfoMapper.selectById(userId);
		if(userInfo == null){
			throw new GuiguException(201, "用户不存在");
		}
		UserInfoVo userInfoVo = new UserInfoVo();
		BeanUtils.copyProperties(userInfo, userInfoVo);
		return userInfoVo;
	}

	@Override
	public Map<Long, String> getUserPaidAlbumTrack(Long userId, Long albumId) {
		LambdaQueryWrapper<UserPaidTrack> wrapper = new LambdaQueryWrapper<>();
		wrapper.eq(UserPaidTrack::getUserId, userId);
		wrapper.eq(UserPaidTrack::getAlbumId, albumId);
		List<UserPaidTrack> userPaidTracks = userPaidTrackMapper.selectList(wrapper);

		Map<Long, String> map = userPaidTracks.stream().collect(Collectors.toMap(UserPaidTrack::getTrackId, v -> "1"));
		return map;
	}

	@Override
	public Boolean getUserPaidAlbum(Long userId, Long albumId) {
		LambdaQueryWrapper<UserPaidAlbum> wrapper = new LambdaQueryWrapper<>();
		wrapper.eq(UserPaidAlbum::getUserId, userId);
		wrapper.eq(UserPaidAlbum::getAlbumId, albumId);
		UserPaidAlbum userPaidAlbum = userPaidAlbumMapper.selectOne(wrapper);
		return userPaidAlbum != null;
	}

	@Override
	public Boolean isSubscribe(Long albumId) {
		Long userId = AuthContextHolder.getUserId();
		if (userId == null || albumId == null) {
			return false;
		}
		Query query = new Query(Criteria.where("userId").is(userId).and("albumId").is(albumId));
		long count = mongoTemplate.count(
				query,
				UserSubscribe.class,
				MongoUtil.getCollectionName(MongoUtil.MongoCollectionEnum.USER_SUBSCRIBE, userId)
		);
		return count > 0;
	}

	@Override
	public Boolean subscribe(Long albumId, Boolean subscribed) {
		Long userId = AuthContextHolder.getUserId();
		if (userId == null || albumId == null) {
			throw new GuiguException(201, "用户或专辑参数不完整");
		}

		String collectionName = MongoUtil.getCollectionName(MongoUtil.MongoCollectionEnum.USER_SUBSCRIBE, userId);
		Query query = new Query(Criteria.where("userId").is(userId).and("albumId").is(albumId));

		if (Boolean.FALSE.equals(subscribed)) {
			mongoTemplate.remove(query, UserSubscribe.class, collectionName);
			return false;
		}

		UserSubscribe existing = mongoTemplate.findOne(query, UserSubscribe.class, collectionName);
		if (existing != null) {
			return true;
		}

		UserSubscribe userSubscribe = new UserSubscribe();
		userSubscribe.setId(ObjectId.get().toString());
		userSubscribe.setUserId(userId);
		userSubscribe.setAlbumId(albumId);
		userSubscribe.setCreateTime(new Date());
		mongoTemplate.save(userSubscribe, collectionName);
		return true;
	}

	@Override
	public IPage<UserSubscribeVo> findUserSubscribePage(IPage<UserSubscribeVo> pageParam) {
		Long userId = AuthContextHolder.getUserId();
		if (userId == null) {
			throw new GuiguException(201, "用户未登录");
		}

		String collectionName = MongoUtil.getCollectionName(MongoUtil.MongoCollectionEnum.USER_SUBSCRIBE, userId);
		Query query = new Query(Criteria.where("userId").is(userId));
		long count = mongoTemplate.count(query.limit(-1), UserSubscribe.class, collectionName);
		if (count == 0) {
			return pageParam.setRecords(Collections.emptyList()).setTotal(0);
		}

		Sort sort = Sort.by(Sort.Order.desc("createTime"));
		PageRequest pageAndSort = PageRequest.of(
				(int) ((pageParam.getCurrent() - 1) * pageParam.getSize()),
				(int) pageParam.getSize(),
				sort
		);
		List<UserSubscribe> userSubscribeList = mongoTemplate.find(
				query.with(pageAndSort),
				UserSubscribe.class,
				collectionName
		);
		if (CollectionUtils.isEmpty(userSubscribeList)) {
			return pageParam.setRecords(Collections.emptyList()).setTotal(count);
		}

		List<Long> albumIdList = userSubscribeList.stream()
				.map(UserSubscribe::getAlbumId)
				.collect(Collectors.toList());

		Map<Long, AlbumInfo> albumInfoMap = new HashMap<>();
		try {
			Result<List<AlbumInfo>> albumInfoListResult = albumInfoFeignClient.getAlbumInfoListByIds(albumIdList);
			if (albumInfoListResult != null && !CollectionUtils.isEmpty(albumInfoListResult.getData())) {
				albumInfoMap = albumInfoListResult.getData().stream()
						.collect(Collectors.toMap(AlbumInfo::getId, albumInfo -> albumInfo, (left, right) -> left));
			}
		} catch (Exception e) {
			log.warn("订阅专辑摘要批量查询失败, albumIds={}", albumIdList, e);
		}

		List<UserSubscribeVo> records = new ArrayList<>(userSubscribeList.size());
		for (UserSubscribe userSubscribe : userSubscribeList) {
			UserSubscribeVo vo = new UserSubscribeVo();
			vo.setAlbumId(userSubscribe.getAlbumId());
			vo.setCreateTime(userSubscribe.getCreateTime());

			AlbumInfo albumInfo = albumInfoMap.get(userSubscribe.getAlbumId());
			if (albumInfo != null) {
				vo.setAlbumTitle(albumInfo.getAlbumTitle());
				vo.setCoverUrl(albumInfo.getCoverUrl());
				vo.setIncludeTrackCount(albumInfo.getIncludeTrackCount());
				vo.setIsFinished(albumInfo.getIsFinished() == null ? null : String.valueOf(albumInfo.getIsFinished()));
			}
			records.add(vo);
		}

		return pageParam.setRecords(records).setTotal(count);
	}

	@Override
	public void updateExpireVip() {
		// 1.查询过期的vip
		LambdaQueryWrapper<UserInfo> queryWrapper = new LambdaQueryWrapper<>();
		queryWrapper.eq(UserInfo::getIsVip, 1);
		queryWrapper.lt(UserInfo::getVipExpireTime, new Date());
		queryWrapper.eq(UserInfo::getIsDeleted, 0);

		List<UserInfo> userInfos = userInfoMapper.selectList(queryWrapper);

		// 2.修改
		userInfos.stream().forEach(userInfo -> {
			userInfo.setIsVip(0);
			userInfoMapper.updateById(userInfo);
		});
	}

	@Override
	public TrackStatMqVo prepareTrackStatMqDto(Long albumId, Long trackId, String trackStatType, int count) {
		TrackStatMqVo trackStatMqVo = new TrackStatMqVo();
		trackStatMqVo.setBusinessNo(UUID.randomUUID().toString().replace("-", "")); // 消息去重
		trackStatMqVo.setAlbumId(albumId);
		trackStatMqVo.setTrackId(trackId);
		trackStatMqVo.setStatType(trackStatType);
		trackStatMqVo.setCount(count);
		trackStatMqVo.setBigMapKey(null);
		return trackStatMqVo;
	}

	@Override
	public Boolean collect(Long trackId) {

		Long userId = AuthContextHolder.getUserId();

		String collectionName = MongoUtil.getCollectionName(MongoUtil.MongoCollectionEnum.USER_COLLECT, userId);
		// 1.先判断用户之前有没有收藏过
		if(isCollect(trackId)){
			// 1.1 如果有收藏过，取消收藏
			Query query = new Query(Criteria.where("userId").is(userId).and("trackId").is(trackId));
			mongoTemplate.remove(query, UserCollect.class, collectionName);

			//向Rabbitmq发送取消收藏的消息
			TrackStatMqVo trackStatMqVo = prepareTrackStatMqDto(
					null,
					trackId,
					SystemConstant.TRACK_STAT_COLLECT,
					-1
			);
			rabbitService.sendMessage(
					MqConst.EXCHANGE_TRACK,
					MqConst.ROUTING_TRACK_STAT_UPDATE,
					JSONObject.toJSONString(trackStatMqVo
					));

			return false;
		}
		else{
			// 1.2 如果没有收藏过，收藏
			UserCollect userCollect = new UserCollect();
			userCollect.setId(ObjectId.get().toString());
			userCollect.setUserId(userId);
			userCollect.setTrackId(trackId);
			userCollect.setCreateTime(new Date());
			mongoTemplate.save(userCollect, collectionName);

			//向Rabbitmq发送收藏的消息
			TrackStatMqVo trackStatMqVo = prepareTrackStatMqDto(
					null,
					trackId,
					SystemConstant.TRACK_STAT_COLLECT,
					1
			);
			rabbitService.sendMessage(
					MqConst.EXCHANGE_TRACK,
					MqConst.ROUTING_TRACK_STAT_UPDATE,
					JSONObject.toJSONString(trackStatMqVo
					));

			return true;
		}
	}

	@Override
	public Boolean isCollect(Long trackId) {

		Long userId = AuthContextHolder.getUserId();

		Criteria criteria = Criteria.where("userId").is(userId).and("trackId").is(trackId);
		Query query = new Query(criteria);
		long count = mongoTemplate.count(query, UserCollect.class, MongoUtil.getCollectionName(MongoUtil.MongoCollectionEnum.USER_COLLECT, userId));
		return count > 0;

	}

	@Override
	public IPage<UserCollectVo> findUserCollectPage(IPage<UserCollectVo> pageParam) {

		Long userId = AuthContextHolder.getUserId();

		// 1.构建条件对象
		Criteria criteria = Criteria.where("userId").is(userId);

		// 2.构建查询对象
		Query query = new Query(criteria);

		// 3.构建分页和排序条件对象【mp中分页查询对MySQL查询有效】
		// from: (pn-1)*size size
		// 创建分页请求对象，参数说明：
		// 1. 当前页偏移量：(当前页码-1)*每页大小
		// 2. 每页大小
		// 3. 排序规则
		Sort sort = Sort.by(Sort.Order.desc("updateTime"));
		PageRequest pageAndSort = PageRequest.of(
				(int) ((pageParam.getCurrent() - 1) * pageParam.getSize()),
				(int) pageParam.getSize(),
				sort
		);
		// 将分页和排序条件应用到查询对象
		query.with(pageAndSort);

		// 4.查询总记录数
		// 使用limit(-1)取消分页限制，获取符合条件的总记录数
		// 参数说明：
		// 1. 查询条件对象
		// 2. 实体类类型
		// 3. MongoDB集合名称（根据用户ID动态生成）
		long count = mongoTemplate.count(
				query.limit(-1),
				UserCollect.class,
				MongoUtil.getCollectionName(MongoUtil.MongoCollectionEnum.USER_COLLECT, userId)
		);

		// 5.查询数据
		List<UserCollect> userCollectList = mongoTemplate.find(
				query,
				UserCollect.class,
				MongoUtil.getCollectionName(MongoUtil.MongoCollectionEnum.USER_COLLECT, userId)
		);

		List<Long> trackIdList = userCollectList.stream().map(UserCollect::getTrackId).collect(Collectors.toList());
		// 6.根据声音id集合 查询【声音对象】集合
		Result<List<TrackListVo>> trackListVoResult = albumInfoFeignClient.getTrackListByIds(trackIdList);
		List<TrackListVo> trackListVos = trackListVoResult.getData();
		if(trackListVos == null){
			throw new GuiguException(201, "远程查询声音列表失败");
		}

		//  7.将声音对象的列表集合转成声音对象的Map集合
		Map<Long, TrackListVo> trackListVoMap = trackListVos.stream().collect(
				Collectors.toMap(TrackListVo::getTrackId, v -> v));

		List<UserCollectVo> userCollectVoList = userCollectList.stream().map(userCollect -> {
			UserCollectVo userCollectVo = new UserCollectVo();

			TrackListVo trackListVo = trackListVoMap.get(userCollect.getTrackId());

			userCollectVo.setAlbumId(trackListVo.getAlbumId());
			userCollectVo.setTrackId(trackListVo.getTrackId());
			userCollectVo.setCreateTime(userCollect.getCreateTime());
			userCollectVo.setTrackTitle(trackListVo.getTrackTitle());
			userCollectVo.setCoverUrl(trackListVo.getCoverUrl());
			return userCollectVo;
		}).collect(Collectors.toList());

		return pageParam.setRecords(userCollectVoList).setTotal(count);
	}
}
