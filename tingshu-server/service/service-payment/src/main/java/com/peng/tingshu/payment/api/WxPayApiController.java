package com.peng.tingshu.payment.api;

import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.payment.service.WxPayService;
import com.wechat.pay.java.service.payments.model.Transaction;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@Tag(name = "微信支付接口")
@RestController
@RequestMapping("api/payment/wxPay")
@Slf4j
public class WxPayApiController {

    @Autowired
    private WxPayService wxPayService;

    //  Request URL: http://192.168.200.1:8500/api/payment/wxPay/createJsapi/1301/PBrSdZ4ufok8
    @PostMapping("/createJsapi/{wxPayItemType}/{orderNo}")
    @Operation(summary = "预支付下单")  // 用户可以看到微信的支付二维码。[两个位置都会调到：下商品单或者充值]
    @TingshuLogin
    public Result createJsapi(@PathVariable(value = "wxPayItemType") String wxPayItemType,
                              @PathVariable(value = "orderNo") String orderNo) {

        Map<String, Object> map = wxPayService.createJsapi(wxPayItemType, orderNo);
        return Result.ok(map);
    }

    // Request URL: http://192.168.200.1:8500/api/payment/wxPay/queryPayStatus/H4F2LIiBiHTf
    @GetMapping("/queryPayStatus/{orderNo}")  // 前端主动调用:30s内调用
    @Operation(summary = "查询订单的支付状态")
    @TingshuLogin
    public Result queryPayStatus(@PathVariable(value = "orderNo") String orderNo) {

        Transaction transaction = wxPayService.queryPayStatus(orderNo, AuthContextHolder.getUserId());
        if (transaction != null && transaction.getTradeState().equals(Transaction.TradeStateEnum.SUCCESS)) {
            // 对于订单支付以及充值成功后进行处理
            wxPayService.paySuccess(orderNo, transaction);
            return Result.ok(true);
        } else {
            return Result.ok(false);
        }

    }
}
