package com.peng.tingshu.user.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.peng.tingshu.model.user.UserInfo;
import com.baomidou.mybatisplus.extension.service.IService;
import com.peng.tingshu.vo.album.TrackStatMqVo;
import com.peng.tingshu.vo.user.UserCollectVo;
import com.peng.tingshu.vo.user.UserInfoVo;
import com.peng.tingshu.vo.user.UserSubscribeVo;

import java.util.Map;

public interface UserInfoService extends IService<UserInfo> {

    //微信授权登录
    Map<String, Object> wxLogin(String code);

    Map<String, Object> getNewAccessToken();

    boolean updateUser(UserInfoVo userInfoVo);

    UserInfoVo getUserInfo(Long userId);

    Map<Long, String> getUserPaidAlbumTrack(Long userId, Long albumId);

    Boolean getUserPaidAlbum(Long userId, Long albumId);

    void updateExpireVip();

    TrackStatMqVo prepareTrackStatMqDto(Long albumId, Long trackId, String trackStatPlay, int i);

    Boolean isCollect(Long trackId);

    Boolean collect(Long trackId);

    IPage<UserCollectVo> findUserCollectPage(IPage<UserCollectVo> pageParam);

    Boolean isSubscribe(Long albumId);

    Boolean subscribe(Long albumId, Boolean subscribed);

    IPage<UserSubscribeVo> findUserSubscribePage(IPage<UserSubscribeVo> pageParam);
}
