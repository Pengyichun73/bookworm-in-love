package com.peng.tingshu.user.service.impl;

import com.peng.tingshu.user.strategy.ProcessPaidRecord;
import com.peng.tingshu.user.service.MqOpsService;
import com.peng.tingshu.vo.user.UserPaidRecordVo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * @author love_ovo
 * @ClassName mqOpsServiceImpl.java
 * @createTime 2025年07月08日 23:00:00
 */
@Service
@Slf4j
public class MqOpsServiceImpl implements MqOpsService {


    // key,value:"1001",AlbumTypePaidRecord Bean对象
    // key,value:"1002",TrackTypePaidRecord Bean对象
    // key,value:"1003",VipTypePaidRecord Bean对象
    @Autowired
    private Map<String, ProcessPaidRecord> diffItemTypeMap;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Override
    @org.springframework.transaction.annotation.Transactional(rollbackFor = Exception.class)
    public void listenUserPiedRecord(UserPaidRecordVo userPaidRecordVo) {

        if (userPaidRecordVo.getUserId() == null || userPaidRecordVo.getItemIdList() == null
                || userPaidRecordVo.getItemIdList().isEmpty() || userPaidRecordVo.getOrderNo() == null) {
            throw new com.peng.tingshu.common.execption.GuiguException(400, "权益记录参数无效");
        }
        if (jdbc.queryForList("SELECT id FROM user_info WHERE id=? AND is_deleted=0 FOR UPDATE", userPaidRecordVo.getUserId()).isEmpty()) {
            throw new com.peng.tingshu.common.execption.GuiguException(404, "用户不存在");
        }

        // 1.获取消息的内容
        // Long userId = userPaidRecordVo.getUserId();
        // String orderNo = userPaidRecordVo.getOrderNo();
        String itemType = userPaidRecordVo.getItemType();
        // List<Long> itemIdList = userPaidRecordVo.getItemIdList();

        // 2.根据itemType判断付款项的类型   付款项目类型: 1001-专辑 1002-声音 1003-vip会员

        // 适配器模式不用  策略模式优化(strategy)
        // 适配器模式和策略模式最大的区别就是：
        // 适配器模式需要一个一个去适配 如果适配到自己 才干活 如果没有适配到自己就不干活
        // 策略模式不需要适配 直接能够找到对应的处理器，然后直接干活。

        // 根据Map中的key找打对应的处理器
        ProcessPaidRecord processPaidRecord = diffItemTypeMap.get(itemType);
        if (processPaidRecord == null) {
            throw new com.peng.tingshu.common.execption.GuiguException(400, "权益类型无效");
        }
        // 根据找到的具体处理器 调用处理方法
        processPaidRecord.processDiffItemTypePaidRecord(userPaidRecordVo);
    }
}
