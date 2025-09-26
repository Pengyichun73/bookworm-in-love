package com.peng.tingshu.payment.service;

import com.wechat.pay.java.service.payments.model.Transaction;

import java.util.Map;

public interface WxPayService {

    Map<String, Object> createJsapi(String wxPayItemType, String orderNo);

    Transaction queryPayStatus(String orderNo, Long userId);

    void paySuccess(String orderNo, Transaction transaction);
}
