package com.peng.tingshu.live.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.live.event.LiveMicNotificationEvent;
import com.peng.tingshu.live.mapper.LiveMicRequestMapper;
import com.peng.tingshu.live.mapper.LiveRoomMapper;
import com.peng.tingshu.live.model.LiveMicRequest;
import com.peng.tingshu.model.live.LiveRoom;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.List;

@Service
public class LiveMicService {

    private final LiveMicRequestMapper micRequestMapper;
    private final LiveRoomMapper liveRoomMapper;
    private final ApplicationEventPublisher eventPublisher;

    public LiveMicService(LiveMicRequestMapper micRequestMapper,
                          LiveRoomMapper liveRoomMapper,
                          ApplicationEventPublisher eventPublisher) {
        this.micRequestMapper = micRequestMapper;
        this.liveRoomMapper = liveRoomMapper;
        this.eventPublisher = eventPublisher;
    }

    public LiveMicRequest apply(Long roomId, Long userId) {
        LiveRoom room = requireLivingRoom(roomId);
        if (room.getUserId().equals(userId)) {
            throw new GuiguException(201, "主播无需申请连麦");
        }
        LiveMicRequest existing = micRequestMapper.selectOne(new LambdaQueryWrapper<LiveMicRequest>()
                .eq(LiveMicRequest::getRoomId, roomId)
                .eq(LiveMicRequest::getUserId, userId));
        if (existing != null) {
            if (LiveMicRequest.STATUS_PENDING.equals(existing.getStatus())) {
                return existing;
            }
            if (LiveMicRequest.STATUS_APPROVED.equals(existing.getStatus())) {
                return existing;
            }
            existing.setStatus(LiveMicRequest.STATUS_PENDING);
            existing.setUpdateTime(new Date());
            micRequestMapper.updateById(existing);
            eventPublisher.publishEvent(LiveMicNotificationEvent.applied(roomId, userId));
            return existing;
        }
        LiveMicRequest request = new LiveMicRequest();
        request.setRoomId(roomId);
        request.setUserId(userId);
        request.setStatus(LiveMicRequest.STATUS_PENDING);
        request.setCreateTime(new Date());
        request.setUpdateTime(new Date());
        try {
            micRequestMapper.insert(request);
        } catch (DuplicateKeyException e) {
            return micRequestMapper.selectOne(new LambdaQueryWrapper<LiveMicRequest>()
                    .eq(LiveMicRequest::getRoomId, roomId)
                    .eq(LiveMicRequest::getUserId, userId));
        }
        eventPublisher.publishEvent(LiveMicNotificationEvent.applied(roomId, userId));
        return request;
    }

    public LiveMicRequest handle(Long requestId, Long hostId, boolean approve) {
        LiveMicRequest request = micRequestMapper.selectById(requestId);
        if (request == null) {
            throw new GuiguException(201, "连麦申请不存在");
        }
        LiveRoom room = liveRoomMapper.selectById(request.getRoomId());
        if (room == null) {
            throw new GuiguException(201, "直播间不存在");
        }
        if (!room.getUserId().equals(hostId)) {
            throw new GuiguException(201, "只有主播可以处理连麦申请");
        }
        if (!LiveMicRequest.STATUS_PENDING.equals(request.getStatus())) {
            throw new GuiguException(201, "该申请已处理");
        }
        request.setStatus(approve ? LiveMicRequest.STATUS_APPROVED : LiveMicRequest.STATUS_REJECTED);
        request.setUpdateTime(new Date());
        micRequestMapper.updateById(request);
        eventPublisher.publishEvent(LiveMicNotificationEvent.handled(
                request.getRoomId(), request.getUserId(), approve));
        return request;
    }

    public List<LiveMicRequest> pending(Long roomId, Long hostId) {
        LiveRoom room = liveRoomMapper.selectById(roomId);
        if (room == null) {
            throw new GuiguException(201, "直播间不存在");
        }
        if (!room.getUserId().equals(hostId)) {
            throw new GuiguException(201, "只有主播可以查看待处理申请");
        }
        return micRequestMapper.selectList(new LambdaQueryWrapper<LiveMicRequest>()
                .eq(LiveMicRequest::getRoomId, roomId)
                .eq(LiveMicRequest::getStatus, LiveMicRequest.STATUS_PENDING)
                .orderByAsc(LiveMicRequest::getCreateTime));
    }

    public LiveMicRequest current(Long roomId, Long userId) {
        return micRequestMapper.selectOne(new LambdaQueryWrapper<LiveMicRequest>()
                .eq(LiveMicRequest::getRoomId, roomId)
                .eq(LiveMicRequest::getUserId, userId));
    }

    private LiveRoom requireLivingRoom(Long roomId) {
        LiveRoom room = liveRoomMapper.selectById(roomId);
        if (room == null) {
            throw new GuiguException(201, "直播间不存在");
        }
        if (!"1".equals(room.getStatus())) {
            throw new GuiguException(201, "直播已结束，无法申请连麦");
        }
        return room;
    }
}
