package com.peng.tingshu.user.client.impl;


import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.model.user.VipServiceConfig;
import com.peng.tingshu.user.client.UserInfoFeignClient;
import com.peng.tingshu.vo.user.UserInfoVo;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class UserInfoDegradeFeignClient implements UserInfoFeignClient {
    @Override
    public Result<com.peng.tingshu.vo.user.ListeningPreference> listeningPreference(Long userId) { return Result.fail(); }

    @Override
    public Result<com.peng.tingshu.vo.user.CreatorPageVo> creators(String keyword) { return Result.fail(); }

    @Override
    public Result<com.peng.tingshu.vo.user.PublicCreatorVo> creator(long id) { return Result.fail(); }

    @Override
    public Result<java.util.List<com.peng.tingshu.vo.album.CatalogEvidence>> creatorWorks(long id) { return Result.fail(); }
    @Override
    public Result fulfillPaidOrder(com.peng.tingshu.vo.user.UserPaidRecordVo record) {
        return Result.fail();
    }

    @Override
    public Result<Boolean> isContentAdmin(Long userId) {
        return Result.fail();
    }

    @Override
    public Result<UserInfoVo> getUserInfo(Long userId) {
        return Result.fail();
    }

    @Override
    public Result<Map<Long, String>> getUserPaidAlbumTrack(Long userId, Long albumId) {
        return Result.fail();
    }

    @Override
    public Result<Boolean> getUserPaidAlbum(Long userId, Long albumId) {
        return Result.fail();
    }

    @Override
    public Result<VipServiceConfig> getVipConfigById(Long itemId) {
        return Result.fail();
    }

    @Override
    public Result<String> getUserIdByOpenId(String openId) {
        return Result.fail();
    }

    @Override
    public void updateExpireVip() {
        return;
    }
}
