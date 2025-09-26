package com.peng.tingshu.user.strategy.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.peng.tingshu.album.client.AlbumInfoFeignClient;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.model.album.AlbumInfo;
import com.peng.tingshu.model.user.UserPaidTrack;
import com.peng.tingshu.user.mapper.UserPaidTrackMapper;
import com.peng.tingshu.user.service.UserPaidTrackService;
import com.peng.tingshu.user.strategy.ProcessPaidRecord;
import com.peng.tingshu.vo.user.UserPaidRecordVo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.Assert;

import java.util.List;
import java.util.stream.Collectors;

/**
 * @author love_ovo
 * @ClassName TrackTypePaidRecord.java
 * @createTime 2025年08月03日 22:14:00
 */
@Service(value="1002")
@Slf4j
public class TrackTypePaidRecord implements ProcessPaidRecord {

    @Autowired
    private UserPaidTrackService userPaidTrackService;
    @Autowired
    private AlbumInfoFeignClient albumInfoFeignClient;

    @Override
    public void processDiffItemTypePaidRecord(UserPaidRecordVo userPaidRecordVo) {

        String orderNo = userPaidRecordVo.getOrderNo();
        Long userId = userPaidRecordVo.getUserId();
        List<Long> itemIdList = userPaidRecordVo.getItemIdList();

        // 1.幂等性校验（检查该订单是否已经在流水表中，如果在不用保存，反之保存）
        LambdaQueryWrapper<UserPaidTrack> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(UserPaidTrack::getOrderNo, orderNo);
        queryWrapper.eq(UserPaidTrack::getUserId, userId);
        UserPaidTrack userPaidTrack = userPaidTrackService.getOne(queryWrapper);
        if (userPaidTrack != null) {
            log.error("该声音类型的流水已经记录过");
            return;
        }

        // 通过声音id获取专辑id
        Result<AlbumInfo> albumInfoResult = albumInfoFeignClient.getAlbumInfoByTrackId(itemIdList.get(0));
        AlbumInfo albumInfoResultData = albumInfoResult.getData();
        Assert.notNull(albumInfoResultData, "远程调用专辑微服务获取专辑信息失败");

        // 2.保存流水
        List<UserPaidTrack> userPaidTrackList = itemIdList.stream().map(trackId -> {
            UserPaidTrack userPaidTrack1 = new UserPaidTrack();
            userPaidTrack1.setUserId(userId);
            userPaidTrack1.setOrderNo(orderNo);
            userPaidTrack1.setTrackId(trackId);
            userPaidTrack1.setAlbumId(albumInfoResultData.getId());
            return userPaidTrack1;
        }).collect(Collectors.toList());

        boolean b = userPaidTrackService.saveBatch(userPaidTrackList);
        log.info("保存流水：{}", b ? "success" : "fail");
    }
}
