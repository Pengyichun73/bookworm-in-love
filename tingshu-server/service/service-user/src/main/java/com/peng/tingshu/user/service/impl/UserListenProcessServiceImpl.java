package com.peng.tingshu.user.service.impl;

import com.alibaba.fastjson.JSONObject;
import com.peng.tingshu.common.constant.SystemConstant;
import com.peng.tingshu.common.rabbit.constant.MqConst;
import com.peng.tingshu.common.rabbit.service.RabbitService;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.common.util.MongoUtil;
import com.peng.tingshu.model.user.UserListenProcess;
import com.peng.tingshu.user.service.UserInfoService;
import com.peng.tingshu.user.service.UserListenProcessService;
import com.peng.tingshu.vo.album.TrackStatMqVo;
import com.peng.tingshu.vo.user.UserListenProcessVo;
import lombok.extern.slf4j.Slf4j;
import org.bson.types.ObjectId;
import org.joda.time.DateTime;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.TimeUnit;

@Service
@Slf4j
@SuppressWarnings({"unchecked", "rawtypes"})
public class UserListenProcessServiceImpl implements UserListenProcessService {

	@Autowired
	private UserInfoService userInfoService;
	@Autowired
	private RabbitService rabbitService;
	@Autowired
	private MongoTemplate mongoTemplate;
	@Autowired
	private StringRedisTemplate redisTemplate;

	@Override
	public BigDecimal getTrackBreakSecond(Long trackId) {
		UserListenProcess process = findTrackProgress(trackId);
		return process == null ? new BigDecimal("0.00") : process.getBreakSecond();
	}

	@Override
	public Map<Object, Object> getTrackProgress(Long trackId) {
		return progressMetadata(findTrackProgress(trackId));
	}

	private UserListenProcess findTrackProgress(Long trackId) {
		Long userId = AuthContextHolder.getUserId();

		// 1.构建条件对象
		Criteria criteria = Criteria.where("userId").is(userId).and("trackId").is(trackId);

		// 2.构建查询对象并且将条件对象放到查询对象中去
		Query query = new Query(criteria);

		// 3.利用查询对象
		/**
		 * 两个参数
		 * param1:query
		 * param2:实体类
		 * 三个参数：
		 * param1:query
		 * param2:实体类
		 * param3:集合名（表名）
		 *
		 * 我们应用的要求：
		 * 用户id:1-100:  1...100
		 * 用户id:101-200 1...100   101%100=1 102%100=2 103%100=3 200%100=0
		 * 以 id % 100 来构建一个mongoDB的集合名
		 * 真正的表明：userListenProcess_1（1,101,201,301,1001...） userListenProcess_2（2,102,202,302...）
		 */
		String collectionName = MongoUtil.getCollectionName(MongoUtil.MongoCollectionEnum.USER_LISTEN_PROCESS, userId);
		return mongoTemplate.findOne(query, UserListenProcess.class, collectionName);
	}

	@Override
	public void updateListenProcess(UserListenProcessVo userListenProcessVo) {

		Long userId = AuthContextHolder.getUserId();

		// 1.构建条件对象
		Criteria criteria = Criteria.where("userId").is(userId).and("trackId").is(userListenProcessVo.getTrackId());

		// 2.构建查询对象
		Query query = new Query(criteria);

		// 3.开始查询
		String collectionName = MongoUtil.getCollectionName(MongoUtil.MongoCollectionEnum.USER_LISTEN_PROCESS, userId);
		UserListenProcess userListenProcess = mongoTemplate.findOne(query, UserListenProcess.class, collectionName);

		if (userListenProcess == null) {
			// 保存声音的播放进度
			userListenProcess = new UserListenProcess();
			userListenProcess.setId(ObjectId.get().toString());
			userListenProcess.setUserId(userId);
			userListenProcess.setAlbumId(userListenProcessVo.getAlbumId());
			userListenProcess.setTrackId(userListenProcessVo.getTrackId());
			userListenProcess.setBreakSecond(userListenProcessVo.getBreakSecond());
			userListenProcess.setIsShow(1); // 是否显示
			userListenProcess.setCreateTime(new Date());
			userListenProcess.setUpdateTime(new Date());
			UserListenProcess saveFlag = mongoTemplate.save(userListenProcess, collectionName);
			log.info("保存声音进度：{}", saveFlag != null ? "success" : "fail");
		} else {
			// 修改声音的播放进度
			userListenProcess.setBreakSecond(userListenProcessVo.getBreakSecond());
			userListenProcess.setUpdateTime(new Date());
			// 只有当文档id 存在的时候 save的作用是修改 反之则是新增一个文档
			UserListenProcess updateFlag = mongoTemplate.save(userListenProcess, collectionName);
			log.info("修改声音进度：{}", updateFlag != null ? "success" : "fail");
		}

		// 更新MySQL中声音以及专辑的播放量（专辑0401  声音0701）
		// think:发送很多重复的消息给下游  下游重复监听到同一个消息的多次--->声音的播放量一直会增强
		// 对于同一个声音 在同一天 同一个用户不管听多少次 只让这个声音的播放量+1.
		// 两个维度：维度一：上游只发一次  下游就只会接收到一次
		//          维度二：上游无限发，下游做幂等性校验，只处理一次。

		// 锁机制：分布式锁实现（redis:setIfAbsent(String)、bitmap/mysql/zk/redisson）

		// 构建Redis bitmap的key，格式：user:track:日期:声音ID
		String bitMapKey = "user:track:" + new DateTime().toString("yyyy-MM-dd") + ":" + userListenProcessVo.getTrackId();
		log.info("当前构建的bitmap的key：{}", bitMapKey);
		// 检查该用户今天是否已经记录过该声音的播放（bitmap位检查）
		Boolean aBoolean = redisTemplate.opsForValue().getBit(bitMapKey, userId);
		if (!aBoolean) {
			log.info("用户当天没有播放过该声音，开始记录用户播放量");
			// 设置bit位为true，标记该用户今天已播放过该声音
			redisTemplate.opsForValue().setBit(bitMapKey, userId, true);
			// 设置key的过期时间为1天（避免数据无限增长）
			redisTemplate.expire(bitMapKey, 1, TimeUnit.DAYS);

			// 准备消息队列数据：专辑ID、声音ID、播放量统计类型、增量值
			TrackStatMqVo trackStatMqVo = userInfoService.prepareTrackStatMqDto(
					userListenProcessVo.getAlbumId(),
					userListenProcessVo.getTrackId(),
					SystemConstant.TRACK_STAT_PLAY,
					1);

			//将BigMapKey设计进去预防异常情况，需要进行解锁操作
			trackStatMqVo.setBigMapKey(bitMapKey);

			// 发送消息到RabbitMQ，更新播放量统计
			rabbitService.sendMessage(
					MqConst.EXCHANGE_TRACK,
					MqConst.ROUTING_TRACK_STAT_UPDATE,
					JSONObject.toJSONString(trackStatMqVo));
		}
	}

	@Override
	public Map<Object, Object> getLatelyTrack() {

		Long userId = AuthContextHolder.getUserId();

		Criteria criteria = Criteria.where("userId").is(userId);
		Sort sort = Sort.by(Sort.Order.desc("updateTime"));

		Query query = new Query(criteria);
		query.with(sort);

		UserListenProcess userListenProcess = mongoTemplate.findOne(
				query,
				UserListenProcess.class,
				MongoUtil.getCollectionName(MongoUtil.MongoCollectionEnum.USER_LISTEN_PROCESS, userId)
		);

		if(userListenProcess == null){
			// 当前用户没有播放过任何声音
			return null;
		}
		return progressMetadata(userListenProcess);
	}

	private Map<Object, Object> progressMetadata(UserListenProcess process) {
		if (process == null) return null;
		Map<Object, Object> metadata = new HashMap<>();
		metadata.put("albumId", process.getAlbumId());
		metadata.put("trackId", process.getTrackId());
		metadata.put("breakSecond", process.getBreakSecond());
		metadata.put("updatedAt", process.getUpdateTime() == null ? null : process.getUpdateTime().getTime());
		return metadata;
	}
}
