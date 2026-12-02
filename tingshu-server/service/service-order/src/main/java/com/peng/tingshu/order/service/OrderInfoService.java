package com.peng.tingshu.order.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.peng.tingshu.model.order.OrderInfo;
import com.baomidou.mybatisplus.extension.service.IService;
import com.peng.tingshu.vo.order.OrderInfoVo;
import com.peng.tingshu.vo.order.TradeVo;

import java.util.Map;

public interface OrderInfoService extends IService<OrderInfo> {


    OrderInfoVo trade(TradeVo tradeVo);

    Map<String, Object> submitOrder(OrderInfoVo orderInfoVo);

    OrderInfo saveOrderInfo(OrderInfoVo orderInfoVo, Long userId, String orderNo);

    void PaySuccess(Long userId, String orderNo);

    OrderInfo getOrderInfo(String orderNo, Long userId);

    IPage<OrderInfo> findUserPage(IPage<OrderInfo> orderInfoPage, Long userId);
}
