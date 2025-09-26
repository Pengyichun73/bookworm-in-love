package com.peng.tingshu.order.adapter.impl;


import com.peng.tingshu.order.adapter.PayWay;
import com.peng.tingshu.vo.order.OrderInfoVo;
import org.springframework.stereotype.Service;


@Service
public class ZhifubaoPayWayImpl implements PayWay {
    @Override
    public boolean isSupport(String payWay) {

        return "1102".equals(payWay);
    }

    @Override
    public void dealPayWay(OrderInfoVo orderInfoVo, Long userId, String orderNo) {
        // 支付宝支付逻辑  TODO
    }

}
