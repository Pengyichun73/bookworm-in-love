package com.peng.tingshu.album.service;

import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.user.client.UserInfoFeignClient;
import org.springframework.stereotype.Service;

@Service
public class ContentPermissionService {

    private final UserInfoFeignClient userInfoFeignClient;
    private final org.springframework.data.redis.core.StringRedisTemplate redisTemplate;

    public ContentPermissionService(UserInfoFeignClient userInfoFeignClient,
                                    org.springframework.data.redis.core.StringRedisTemplate redisTemplate) {
        this.userInfoFeignClient = userInfoFeignClient;
        this.redisTemplate = redisTemplate;
    }

    public void requireMediaOwner(String fileId) {
        String owner = redisTemplate.opsForValue().get("vod:upload:owner:" + fileId);
        if (owner == null) { throw new GuiguException(403, "音频上传凭据不存在或已过期，请重新上传"); }
        requireOwnerOrAdmin(Long.valueOf(owner));
    }

    public void requireContentAdmin() {
        Long userId = AuthContextHolder.getUserId();
        if (userId == null) throw new GuiguException(208, "请先登录");
        Result<Boolean> result = userInfoFeignClient.isContentAdmin(userId);
        if (result == null || !Integer.valueOf(200).equals(result.getCode())) {
            throw new GuiguException(503, "权限校验服务暂不可用");
        }
        if (!Boolean.TRUE.equals(result.getData())) throw new GuiguException(403, "需要超级管理员权限");
    }

    public void requireOwnerOrAdmin(Long ownerId) {
        Long userId = AuthContextHolder.getUserId();
        if (userId == null) {
            throw new GuiguException(208, "请先登录");
        }
        if (isOwnerOrAdmin(ownerId)) return;
        throw new GuiguException(403, "无权管理他人的内容");
    }

    public boolean isOwnerOrAdmin(Long ownerId) {
        Long userId = AuthContextHolder.getUserId();
        if (userId == null) return false;
        if (userId.equals(ownerId)) return true;
        Result<Boolean> result = userInfoFeignClient.isContentAdmin(userId);
        if (result == null || !Integer.valueOf(200).equals(result.getCode())) {
            throw new GuiguException(503, "权限校验服务暂不可用");
        }
        return Boolean.TRUE.equals(result.getData());
    }
}
