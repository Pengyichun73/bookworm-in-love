package com.peng.tingshu.order.rpc;


import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.model.order.OrderInfo;
import com.peng.tingshu.order.service.OrderInfoService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;


@RestController
@RequestMapping("/api/inner/orderinfo")
public class OrderInfoRpcController {

    @Autowired
    private OrderInfoService orderInfoService;

    @GetMapping("/getOrderInfoByOrderNo/{orderNo}/{userId}")
    Result<OrderInfo> getOrderInfoByOrderNo(@PathVariable(value = "orderNo") String orderNo, @PathVariable(value = "userId") Long userId) {
        OrderInfo orderInfo = orderInfoService.getOrderInfo(orderNo, userId);
        return Result.ok(orderInfo);
    }

}
