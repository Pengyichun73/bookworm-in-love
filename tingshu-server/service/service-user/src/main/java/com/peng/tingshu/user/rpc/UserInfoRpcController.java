package com.peng.tingshu.user.rpc;


import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.model.user.UserInfo;
import com.peng.tingshu.model.user.VipServiceConfig;
import com.peng.tingshu.user.service.UserInfoService;
import com.peng.tingshu.user.mapper.WebUserRoleMapper;
import com.peng.tingshu.user.service.VipServiceConfigService;
import com.peng.tingshu.vo.user.UserInfoVo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/inner/userinfo")
public class UserInfoRpcController {
    @Autowired
    private com.peng.tingshu.user.service.PublicCreatorService publicCreators;

    @Autowired
    private com.peng.tingshu.user.service.PersonalProfileService personalProfiles;

    @GetMapping("/listening-preference/{userId}")
    public Result<com.peng.tingshu.vo.user.ListeningPreference> listeningPreference(@PathVariable Long userId) {
        return Result.ok(personalProfiles.preference(userId));
    }

    @GetMapping("/creators")
    public Result<com.peng.tingshu.vo.user.CreatorPageVo> creators(@org.springframework.web.bind.annotation.RequestParam(defaultValue = "") String q) {
        return Result.ok(publicCreators.searchForAssistant(q));
    }

    @GetMapping("/creators/{id}")
    public Result<com.peng.tingshu.vo.user.PublicCreatorVo> creator(@PathVariable long id) {
        return Result.ok(publicCreators.profile(id));
    }

    @GetMapping("/creators/{id}/works")
    public Result<java.util.List<com.peng.tingshu.vo.album.CatalogEvidence>> creatorWorks(@PathVariable long id) {
        var page = publicCreators.albums(id, 1, 5);
        var records = (java.util.List<java.util.Map<String, Object>>) page.get("records");
        return Result.ok(records.stream().map(row -> new com.peng.tingshu.vo.album.CatalogEvidence(
                ((Number) row.get("id")).longValue(), row.get("albumTitle").toString(), "/album/" + row.get("id"),
                "该创作者的公开专辑；收费规则=" + row.get("payType"), "catalog")).toList());
    }
    @Autowired
    private com.peng.tingshu.user.service.MqOpsService paidRecords;

    @org.springframework.web.bind.annotation.PostMapping("/fulfillPaidOrder")
    public Result fulfillPaidOrder(@org.springframework.web.bind.annotation.RequestBody com.peng.tingshu.vo.user.UserPaidRecordVo record) {
        paidRecords.listenUserPiedRecord(record);
        return Result.ok();
    }


    @Autowired
    private UserInfoService userInfoService;

    @Autowired
    private WebUserRoleMapper roleMapper;

    @GetMapping("/isContentAdmin/{userId}")
    public Result<Boolean> isContentAdmin(@PathVariable Long userId) {
        return Result.ok(roleMapper.findRoles(userId).contains("SUPER_ADMIN"));
    }

    @Autowired
    private VipServiceConfigService vipServiceConfigService;

    @GetMapping("/getUserInfo/{userId}")
    Result<UserInfoVo> getUserInfo(@PathVariable(value = "userId") Long userId) {
        UserInfoVo userInfoVo = userInfoService.getUserInfo(userId);
        return Result.ok(userInfoVo);
    }

    @GetMapping("/getUserPaidAlbumTrack/{userId}/{albumId}")
    Result<Map<Long, String>> getUserPaidAlbumTrack(@PathVariable(value = "userId") Long userId, @PathVariable(value = "albumId") Long albumId) {
        Map<Long, String> map = userInfoService.getUserPaidAlbumTrack(userId, albumId);
        return Result.ok(map);
    }

    @GetMapping("/getUserPaidAlbum/{userId}/{albumId}")
    Result<Boolean> getUserPaidAlbum(@PathVariable(value = "userId") Long userId, @PathVariable(value = "albumId") Long albumId) {
        Boolean isPaidAlbum = userInfoService.getUserPaidAlbum(userId, albumId);
        return Result.ok(isPaidAlbum);
    }

    @GetMapping("/getVipConfigById/{itemId}")
    Result<VipServiceConfig> getVipConfigById(@PathVariable(value = "itemId") Long itemId) {
        VipServiceConfig vipServiceConfig = vipServiceConfigService.getById(itemId);
        return Result.ok(vipServiceConfig);
    }

    @GetMapping("/getUserIdByOpenId/{openId}")
    Result<String> getUserIdByOpenId(@PathVariable(value = "openId") String openId) {
        LambdaQueryWrapper<UserInfo> wrapper = new LambdaQueryWrapper<UserInfo>();
        wrapper.eq(UserInfo::getWxOpenId, openId);
        UserInfo userInfo = userInfoService.getOne(wrapper);
        return Result.ok(userInfo.getId().toString());
    }

    @GetMapping("/updateExpireVip")
    void updateExpireVip() {
        userInfoService.updateExpireVip();
    }
}
