package com.peng.tingshu.order.adapter.impl;


import com.peng.tingshu.common.rabbit.constant.MqConst;
import com.peng.tingshu.common.rabbit.service.RabbitService;
import com.peng.tingshu.order.adapter.PayWay;
import com.peng.tingshu.order.service.OrderInfoService;
import com.peng.tingshu.vo.order.OrderInfoVo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;


@Service
public class WxPayWayImpl implements PayWay {

    @Autowired
    private RabbitService rabbitService;
    @Autowired
    private OrderInfoService orderInfoService;

    @Override
    public boolean isSupport(String payWay) {
        return "1101".equals(payWay);
    }

    @Override
    public void dealPayWay(OrderInfoVo orderInfoVo, Long userId, String orderNo) {

        // 1. 微信支付逻辑 到Rabbit中写
        orderInfoService.saveOrderInfo(orderInfoVo, userId, orderNo);

        // 2.延时(30min)关单  给rabbitmq的延时交换机发送一条消息

        rabbitService.sendDealyMessage(MqConst.EXCHANGE_CANCEL_ORDER, MqConst.ROUTING_CANCEL_ORDER, orderNo,60); // 测试使用
//        rabbitService.sendDealyMessage(MqConst.EXCHANGE_CANCEL_ORDER, MqConst.ROUTING_CANCEL_ORDER, orderNo,60*30); // 线上使用
    }
}
