package com.peng.tingshu.order.client;

import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.model.order.OrderInfo;
import com.peng.tingshu.order.client.impl.OrderInfoDegradeFeignClient;
import com.peng.tingshu.vo.order.OrderPageVo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * <p>
 * 产品列表API接口
 * </p>
 *
 * @author qy
 */
@FeignClient(value = "service-order", fallback = OrderInfoDegradeFeignClient.class, path = "/api/inner/orderinfo")
public interface OrderInfoFeignClient {

        @GetMapping("/getOrderInfoByOrderNo/{orderNo}/{userId}")
        Result<OrderInfo> getOrderInfoByOrderNo(@PathVariable(value = "orderNo") String orderNo, @PathVariable(value = "userId") Long userId);

        @GetMapping("/findUserPage/{userId}/{page}/{limit}")
        Result<OrderPageVo> findUserPage(@PathVariable(value = "userId") Long userId,
                                        @PathVariable(value = "page") Long page,
                                        @PathVariable(value = "limit") Long limit);

}
