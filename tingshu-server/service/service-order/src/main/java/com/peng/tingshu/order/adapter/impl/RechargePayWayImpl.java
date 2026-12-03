package com.peng.tingshu.order.adapter.impl;

import com.peng.tingshu.account.client.UserAccountFeignClient;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.order.adapter.PayWay;
import com.peng.tingshu.order.service.OrderInfoService;
import com.peng.tingshu.vo.account.AccountLockVo;
import com.peng.tingshu.vo.order.OrderInfoVo;
import org.springframework.stereotype.Service;

@Service
public class RechargePayWayImpl implements PayWay {
    private final OrderInfoService orders;
    private final UserAccountFeignClient accounts;

    public RechargePayWayImpl(@org.springframework.context.annotation.Lazy OrderInfoService orders, UserAccountFeignClient accounts) {
        this.orders = orders;
        this.accounts = accounts;
    }

    @Override
    public boolean isSupport(String payWay) {
        return "1103".equals(payWay);
    }

    @Override
    public void dealPayWay(OrderInfoVo quote, Long userId, String orderNo) {
        orders.saveOrderInfo(quote, userId, orderNo);
        AccountLockVo payment = new AccountLockVo();
        payment.setUserId(userId);
        payment.setOrderNo(orderNo);
        payment.setAmount(quote.getOrderAmount());
        payment.setContent(quote.getOrderDetailVoList().get(0).getItemName());
        Result result = accounts.payBalance(payment);
        if (result == null || !Integer.valueOf(200).equals(result.getCode())) {
            throw new GuiguException(409, result == null ? "余额支付暂不可用" : result.getMessage());
        }
    }
}
