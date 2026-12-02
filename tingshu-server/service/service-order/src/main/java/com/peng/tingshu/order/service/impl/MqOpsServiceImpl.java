package com.peng.tingshu.order.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.peng.tingshu.model.order.LocalMsg;
import com.peng.tingshu.order.mapper.LocalMsgMapper;
import com.peng.tingshu.order.mapper.OrderInfoMapper;
import com.peng.tingshu.order.service.MqOpsService;
import com.peng.tingshu.order.service.OrderInfoService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * @author love_ovo
 * @ClassName MqOpsServiceImpl.java
 * @createTime 2025年07月27日 22:23:00
 */
@Service
@Slf4j
public class MqOpsServiceImpl implements MqOpsService {

    @Autowired
    private OrderInfoMapper orderInfoMapper;
    @Autowired
    private LocalMsgMapper localMsgMapper;

    @Override
    public void updateLocalMsgStatus(String content) {
        LambdaQueryWrapper<LocalMsg> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(LocalMsg::getMsgContent, content);
        LocalMsg localMsg = localMsgMapper.selectOne(wrapper);
        if(localMsg != null){
            localMsg.setStatus(1);
            localMsgMapper.updateById(localMsg);
        }
    }

    @Override
    @com.peng.tingshu.common.trace.AuditLog(action = "ORDER_CLOSE_PROCESS", resourceType = "order", resourceId = "#p0")
    public void cancelOrder(String orderNo) {

        int count = orderInfoMapper.cancelOrder(orderNo);
        log.info("关闭订单：{}",count>0?"success":"fail");

    }
}
