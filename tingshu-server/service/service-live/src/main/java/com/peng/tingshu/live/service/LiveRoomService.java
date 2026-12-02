package com.peng.tingshu.live.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.live.config.LiveCssProperties;
import com.peng.tingshu.live.mapper.LiveRoomMapper;
import com.peng.tingshu.live.mapper.LiveTagMapper;
import com.peng.tingshu.live.vo.LiveRoomCreateVo;
import com.peng.tingshu.live.vo.LiveRoomVo;
import com.peng.tingshu.live.vo.LiveScheduleVo;
import com.peng.tingshu.model.live.LiveRoom;
import com.peng.tingshu.model.live.LiveTag;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.user.client.UserInfoFeignClient;
import com.peng.tingshu.vo.user.UserInfoVo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Service
public class LiveRoomService {

    private static final String STATUS_LIVING = "1";
    private static final String STATUS_ENDED = "2";
    private static final int MAX_LIVE_TITLE_LENGTH = 100;

    private final LiveRoomMapper liveRoomMapper;
    private final LiveTagMapper liveTagMapper;
    private final LiveCssProperties cssProperties;
    private final LiveStreamAddressService addressService;
    private final UserInfoFeignClient userInfoFeignClient;

    public LiveRoomService(LiveRoomMapper liveRoomMapper,
                           LiveTagMapper liveTagMapper,
                           LiveCssProperties cssProperties,
                           LiveStreamAddressService addressService,
                           UserInfoFeignClient userInfoFeignClient) {
        this.liveRoomMapper = liveRoomMapper;
        this.liveTagMapper = liveTagMapper;
        this.cssProperties = cssProperties;
        this.addressService = addressService;
        this.userInfoFeignClient = userInfoFeignClient;
    }

    public List<LiveTag> findAllTags() {
        return liveTagMapper.selectList(new LambdaQueryWrapper<LiveTag>()
                .orderByAsc(LiveTag::getOrderNum)
                .orderByAsc(LiveTag::getId));
    }

    public List<LiveRoomVo> findLiveList() {
        List<LiveRoom> rooms = liveRoomMapper.selectList(new LambdaQueryWrapper<LiveRoom>()
                .orderByDesc(LiveRoom::getCreateTime));
        Map<Long, UserInfoVo> hosts = loadHosts(rooms);
        return rooms.stream()
                .map(room -> toVo(room, null, hosts.get(room.getUserId())))
                .collect(Collectors.toList());
    }

    public LiveRoomVo getById(Long id, Long currentUserId) {
        LiveRoom room = liveRoomMapper.selectById(id);
        if (room == null) {
            throw new GuiguException(201, "直播间不存在");
        }
        return toVo(room, currentUserId, loadHost(room.getUserId()));
    }

    public LiveRoomVo getCurrentLive(Long userId) {
        LiveRoom room = liveRoomMapper.selectOne(new LambdaQueryWrapper<LiveRoom>()
                .eq(LiveRoom::getUserId, userId)
                .orderByDesc(LiveRoom::getCreateTime)
                .last("limit 1"));
        if (room == null) {
            return null;
        }
        return toVo(room, userId, loadHost(room.getUserId()));
    }

    public LiveRoomVo saveLiveRoom(LiveRoomCreateVo createVo, Long userId) {
        if (createVo == null || !StringUtils.hasText(createVo.getLiveTitle())) {
            throw new GuiguException(201, "直播标题不能为空");
        }
        if (createVo.getLiveTitle().trim().length() > MAX_LIVE_TITLE_LENGTH) {
            throw new GuiguException(201, "直播标题不能超过100个字符");
        }

        long now = System.currentTimeMillis();
        String streamName = cssProperties.getAppName() + "_" + userId + "_" + now;
        long expireSeconds = cssProperties.getExpireSeconds() == null ? 7200L : cssProperties.getExpireSeconds();
        long expireAtSeconds = now / 1000 + expireSeconds;

        LiveRoom room = new LiveRoom();
        room.setUserId(userId);
        room.setCoverUrl(createVo.getCoverUrl());
        room.setLiveTitle(createVo.getLiveTitle().trim());
        room.setViewCount(0);
        room.setStatus(STATUS_LIVING);
        room.setTagId(createVo.getTagId());
        room.setAppName(cssProperties.getAppName());
        room.setStreamName(streamName);
        room.setExpireTime(new Date(expireAtSeconds * 1000));
        room.setLongitude(createVo.getLongitude());
        room.setLatitude(createVo.getLatitude());
        room.setLocation(createVo.getLocation());

        LiveStreamAddressService.LiveStreamAddress address = addressService.build(streamName, expireAtSeconds);
        room.setPushUrl(address.getPushUrl());
        room.setPlayUrl(address.getPlayUrl());

        liveRoomMapper.insert(room);
        return toVo(room, userId, loadHost(room.getUserId()));
    }

    public void increaseViewCount(Long roomId) {
        liveRoomMapper.update(null, new LambdaUpdateWrapper<LiveRoom>()
                .eq(LiveRoom::getId, roomId)
                .setSql("view_count = view_count + 1"));
    }

    public boolean isLiving(Long roomId) {
        LiveRoom room = liveRoomMapper.selectById(roomId);
        return room != null && STATUS_LIVING.equals(room.getStatus());
    }

    public List<LiveScheduleVo> todaySchedule() {
        Date startOfDay = Date.from(LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant());
        List<LiveRoom> rooms = liveRoomMapper.selectList(new LambdaQueryWrapper<LiveRoom>()
                .ge(LiveRoom::getCreateTime, startOfDay)
                .orderByAsc(LiveRoom::getCreateTime));
        Map<Long, UserInfoVo> hosts = loadHosts(rooms);
        return rooms.stream().map(room -> {
            LiveScheduleVo vo = new LiveScheduleVo();
            vo.setRoomId(room.getId());
            vo.setLiveTitle(room.getLiveTitle());
            vo.setStartTime(room.getCreateTime());
            vo.setStatus(room.getStatus());
            UserInfoVo host = hosts.get(room.getUserId());
            if (host != null) {
                vo.setHostNickname(host.getNickname());
            }
            return vo;
        }).collect(Collectors.toList());
    }

    private LiveRoomVo toVo(LiveRoom room, Long currentUserId, UserInfoVo host) {
        LiveRoomVo vo = new LiveRoomVo();
        BeanUtils.copyProperties(room, vo);
        if (host != null) {
            vo.setHostNickname(host.getNickname());
            vo.setHostAvatarUrl(host.getAvatarUrl());
        }

        boolean configured = addressService.isConfigured();
        boolean owner = currentUserId != null && currentUserId.equals(room.getUserId());
        vo.setCssConfigured(configured);
        vo.setOwner(owner);
        vo.setPlayable(configured
                && STATUS_LIVING.equals(room.getStatus())
                && StringUtils.hasText(room.getPlayUrl()));

        if (!owner) {
            vo.setPushUrl(null);
        }
        if (!configured) {
            vo.setPlayUrl(null);
        }
        return vo;
    }

    private Map<Long, UserInfoVo> loadHosts(List<LiveRoom> rooms) {
        Map<Long, UserInfoVo> hosts = new HashMap<>();
        rooms.stream()
                .map(LiveRoom::getUserId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .forEach(userId -> hosts.put(userId, loadHost(userId)));
        return hosts;
    }

    private UserInfoVo loadHost(Long userId) {
        if (userId == null) {
            return null;
        }
        try {
            Result<UserInfoVo> result = userInfoFeignClient.getUserInfo(userId);
            return result == null ? null : result.getData();
        } catch (Exception e) {
            log.debug("主播信息查询失败, userId={}", userId);
            return null;
        }
    }
}
