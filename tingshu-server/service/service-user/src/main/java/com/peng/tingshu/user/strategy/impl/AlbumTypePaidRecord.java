package com.peng.tingshu.user.strategy.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.peng.tingshu.model.user.UserPaidAlbum;
import com.peng.tingshu.user.mapper.UserPaidAlbumMapper;
import com.peng.tingshu.user.strategy.ProcessPaidRecord;
import com.peng.tingshu.vo.user.UserPaidRecordVo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * @author love_ovo
 * @ClassName AlbumTypePaidRecord.java
 * @createTime 2025年08月03日 22:14:00
 */
@Service(value="1001")
@Slf4j
public class AlbumTypePaidRecord implements ProcessPaidRecord {

    @Autowired
    private UserPaidAlbumMapper userPaidAlbumMapper;

    @Override
    public void processDiffItemTypePaidRecord(UserPaidRecordVo userPaidRecordVo) {

        // 1.幂等性校验（检查该订单是否已经在流水表中，如果在不用保存，反之保存）
        LambdaQueryWrapper<UserPaidAlbum> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(UserPaidAlbum::getOrderNo, userPaidRecordVo.getOrderNo());
        wrapper.eq(UserPaidAlbum::getUserId, userPaidRecordVo.getUserId());
        UserPaidAlbum userPaidAlbum = userPaidAlbumMapper.selectOne(wrapper);
        if (userPaidAlbum != null) {
            log.error("该专辑类型的流水已经记录");
            return;
        }
        // 2.保存流水
        userPaidAlbum = new UserPaidAlbum();
        userPaidAlbum.setOrderNo(userPaidRecordVo.getOrderNo());
        userPaidAlbum.setUserId(userPaidRecordVo.getUserId());
        userPaidAlbum.setAlbumId(userPaidRecordVo.getItemIdList().get(0)); // 专辑id
        int insert = userPaidAlbumMapper.insert(userPaidAlbum);
        log.info("记录专辑流水：{}", insert > 0 ? "success" : "fail");
    }
}
