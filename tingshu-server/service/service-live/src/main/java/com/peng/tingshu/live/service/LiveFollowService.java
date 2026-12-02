package com.peng.tingshu.live.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.live.mapper.LiveFollowMapper;
import com.peng.tingshu.live.mapper.LiveRoomMapper;
import com.peng.tingshu.live.model.LiveFollow;
import com.peng.tingshu.model.live.LiveRoom;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class LiveFollowService {

    private final LiveFollowMapper followMapper;
    private final LiveRoomMapper liveRoomMapper;

    public LiveFollowService(LiveFollowMapper followMapper, LiveRoomMapper liveRoomMapper) {
        this.followMapper = followMapper;
        this.liveRoomMapper = liveRoomMapper;
    }

    public boolean follow(Long hostId, Long userId) {
        if (hostId == null || userId == null) {
            throw new GuiguException(201, "参数不完整");
        }
        if (hostId.equals(userId)) {
            throw new GuiguException(201, "不能关注自己");
        }
        Long hostExists = liveRoomMapper.selectCount(new LambdaQueryWrapper<LiveRoom>()
                .eq(LiveRoom::getUserId, hostId));
        if (hostExists == null || hostExists == 0) {
            throw new GuiguException(201, "该主播不存在");
        }
        if (isFollowing(hostId, userId)) {
            return true;
        }
        LiveFollow follow = new LiveFollow();
        follow.setUserId(userId);
        follow.setHostId(hostId);
        follow.setCreateTime(new Date());
        try {
            followMapper.insert(follow);
        } catch (DuplicateKeyException e) {
            return true;
        }
        return true;
    }

    public boolean unfollow(Long hostId, Long userId) {
        if (hostId == null || userId == null) {
            return false;
        }
        followMapper.delete(new LambdaQueryWrapper<LiveFollow>()
                .eq(LiveFollow::getUserId, userId)
                .eq(LiveFollow::getHostId, hostId));
        return false;
    }

    public boolean isFollowing(Long hostId, Long userId) {
        if (hostId == null || userId == null) {
            return false;
        }
        Long count = followMapper.selectCount(new LambdaQueryWrapper<LiveFollow>()
                .eq(LiveFollow::getUserId, userId)
                .eq(LiveFollow::getHostId, hostId));
        return count != null && count > 0;
    }

    public List<Long> listHostIds(Long userId) {
        if (userId == null) {
            return List.of();
        }
        return followMapper.selectList(new LambdaQueryWrapper<LiveFollow>()
                        .eq(LiveFollow::getUserId, userId))
                .stream()
                .map(LiveFollow::getHostId)
                .collect(Collectors.toList());
    }
}
