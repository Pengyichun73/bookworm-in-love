package com.peng.tingshu.payment.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.peng.tingshu.account.client.UserAccountFeignClient;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.model.account.RechargeInfo;
import com.peng.tingshu.model.order.OrderInfo;
import com.peng.tingshu.model.payment.PaymentInfo;
import com.peng.tingshu.order.client.OrderInfoFeignClient;
import com.peng.tingshu.payment.mapper.PaymentInfoMapper;
import com.peng.tingshu.payment.service.PaymentInfoService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.Assert;

import java.util.Date;

@Service
@SuppressWarnings({"unchecked", "rawtypes"})
public class PaymentInfoServiceImpl extends ServiceImpl<PaymentInfoMapper, PaymentInfo> implements PaymentInfoService {

    @Autowired
    private PaymentInfoMapper paymentInfoMapper;
    @Autowired
    private OrderInfoFeignClient orderInfoFeignClient;
    @Autowired
    private UserAccountFeignClient userAccountFeignClient;

    @Override
    public PaymentInfo savePaymentInfo(String wxPayItemType, String orderNo) {
        Long userId = AuthContextHolder.getUserId();

        // 1.根据订单编号查询该笔订单是否支付过
        LambdaQueryWrapper<PaymentInfo> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(PaymentInfo::getOrderNo, orderNo);
        wrapper.eq(PaymentInfo::getUserId, userId);

        PaymentInfo paymentInfo = paymentInfoMapper.selectOne(wrapper);

        if (paymentInfo == null) {
            // 记录 ---
            paymentInfo = new PaymentInfo();
            paymentInfo.setOrderNo(orderNo);
            paymentInfo.setUserId(userId);
            paymentInfo.setPaymentType(wxPayItemType); // 支付类型（下单  充值）

            // 对于订单处理
            if ("1301".equals(wxPayItemType)) {
                Result<OrderInfo> orderInfoByOrderNo = orderInfoFeignClient.getOrderInfoByOrderNo(orderNo, userId);
                OrderInfo orderInfo = orderInfoByOrderNo.getData();
                Assert.notNull(orderInfo, "远程查询订单微服获取订单信息失败");
                paymentInfo.setPayWay(orderInfo.getPayWay()); // 支付方式（微信 支付宝 零钱）
                paymentInfo.setAmount(orderInfo.getOrderAmount()); // 商品金额
                paymentInfo.setContent(orderInfo.getOrderDetailList().get(0).getItemName());// 商品内容
            } else {
                // 对于充值处理
                Result<RechargeInfo> rechargeInfoByOrderNo = userAccountFeignClient.getRechargeInfoByOrderNo(orderNo, userId);
                RechargeInfo rechargeInfo = rechargeInfoByOrderNo.getData();
                Assert.notNull(rechargeInfo, "远程查询余额微服获取订单信息失败");
                paymentInfo.setPayWay(rechargeInfo.getPayWay()); // 支付方式（微信 支付宝 零钱）
                paymentInfo.setAmount(rechargeInfo.getRechargeAmount());  // 充值金额
                paymentInfo.setContent("充钱了...");// 商品内容
            }

            paymentInfo.setPaymentStatus("1401"); // 未支付
            paymentInfo.setCallbackTime(new Date()); // 回调时间
            paymentInfo.setCallbackContent("");// 回调信息
            paymentInfoMapper.insert(paymentInfo);
        }

        // 返回支付对象
        return paymentInfo;
    }
}
