package com.peng.tingshu.order.client.impl;


import com.peng.tingshu.vo.order.OrderPageVo;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.model.order.OrderInfo;
import com.peng.tingshu.order.client.OrderInfoFeignClient;
import org.springframework.stereotype.Component;

@Component
public class OrderInfoDegradeFeignClient implements OrderInfoFeignClient {

    @Override
    public Result<OrderInfo> getOrderInfoByOrderNo(String orderNo, Long userId) {
        return Result.fail();
    }

    @Override
    public Result<OrderPageVo> findUserPage(Long userId, Long page, Long limit) {
        return Result.fail();
    }
}
