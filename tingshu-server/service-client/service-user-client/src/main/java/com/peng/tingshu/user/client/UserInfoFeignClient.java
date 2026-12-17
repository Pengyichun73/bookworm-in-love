package com.peng.tingshu.user.client;

import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.model.user.UserInfo;
import com.peng.tingshu.model.user.VipServiceConfig;
import com.peng.tingshu.user.client.impl.UserInfoDegradeFeignClient;
import com.peng.tingshu.vo.user.UserInfoVo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.Map;

/**
 * <p>
 * 产品列表API接口
 * </p>
 *
 * @author qy
 */
@FeignClient(value = "service-user", fallback = UserInfoDegradeFeignClient.class, path = "/api/inner/userinfo")
public interface UserInfoFeignClient {
    @GetMapping("/listening-preference/{userId}")
    Result<com.peng.tingshu.vo.user.ListeningPreference> listeningPreference(@PathVariable("userId") Long userId);

    @GetMapping("/creators")
    Result<com.peng.tingshu.vo.user.CreatorPageVo> creators(@org.springframework.web.bind.annotation.RequestParam("q") String keyword);

    @GetMapping("/creators/{id}")
    Result<com.peng.tingshu.vo.user.PublicCreatorVo> creator(@PathVariable("id") long id);

    @GetMapping("/creators/{id}/works")
    Result<java.util.List<com.peng.tingshu.vo.album.CatalogEvidence>> creatorWorks(@PathVariable("id") long id);
    @org.springframework.web.bind.annotation.PostMapping("/fulfillPaidOrder")
    Result fulfillPaidOrder(@org.springframework.web.bind.annotation.RequestBody com.peng.tingshu.vo.user.UserPaidRecordVo record);


    @GetMapping("/isContentAdmin/{userId}")
    Result<Boolean> isContentAdmin(@PathVariable("userId") Long userId);


    @GetMapping("/getUserInfo/{userId}")
    Result<UserInfoVo> getUserInfo(@PathVariable(value = "userId") Long userId);

    @GetMapping("/getUserPaidAlbumTrack/{userId}/{albumId}")
    Result<Map<Long, String>> getUserPaidAlbumTrack(@PathVariable(value = "userId") Long userId, @PathVariable(value = "albumId") Long albumId);

    @GetMapping("/getUserPaidAlbum/{userId}/{albumId}")
    Result<Boolean> getUserPaidAlbum(@PathVariable(value = "userId") Long userId, @PathVariable(value = "albumId") Long albumId);

    @GetMapping("/getVipConfigById/{itemId}")
    Result<VipServiceConfig> getVipConfigById(@PathVariable(value = "itemId") Long itemId);

    @GetMapping("/getUserIdByOpenId/{openId}")
    Result<String> getUserIdByOpenId(@PathVariable(value = "openId") String openId);

    @GetMapping("/updateExpireVip")
    void updateExpireVip();
}
