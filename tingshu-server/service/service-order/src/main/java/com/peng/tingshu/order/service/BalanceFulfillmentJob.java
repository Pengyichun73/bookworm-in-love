package com.peng.tingshu.order.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class BalanceFulfillmentJob {
    private final BalanceCheckoutService checkout;

    public BalanceFulfillmentJob(BalanceCheckoutService checkout) {
        this.checkout = checkout;
    }

    @Scheduled(fixedDelay = 3000)
    public void retry() {
        for (String tradeNo : checkout.pending()) {
            try {
                checkout.fulfill(tradeNo);
            } catch (Exception failure) {
                log.warn("余额订单权益发放等待重试，交易号={}", tradeNo);
            }
        }
    }
}
