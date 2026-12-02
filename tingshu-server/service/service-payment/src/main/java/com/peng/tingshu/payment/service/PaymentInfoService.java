package com.peng.tingshu.payment.service;

import com.peng.tingshu.model.payment.PaymentInfo;
import com.baomidou.mybatisplus.extension.service.IService;

public interface PaymentInfoService extends IService<PaymentInfo> {

    PaymentInfo savePaymentInfo(String wxPayItemType, String orderNo);
}
