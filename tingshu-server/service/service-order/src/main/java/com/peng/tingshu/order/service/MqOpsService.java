package com.peng.tingshu.order.service;

/**
 * @author love_ovo
 * @ClassName MqOpsService.java
 * @createTime 2025年07月27日 22:23:00
 */
public interface MqOpsService {
    /**
     * 修改本地消息表的状态
     *
     * @param content
     */
    void updateLocalMsgStatus(String content);

    /**
     * 关闭订单
     * @param orderNo
     */
    void cancelOrder(String orderNo);
}
