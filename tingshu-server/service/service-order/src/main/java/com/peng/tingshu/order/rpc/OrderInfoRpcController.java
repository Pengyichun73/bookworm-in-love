package com.peng.tingshu.order.rpc;


import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.model.order.OrderInfo;
import com.peng.tingshu.order.service.OrderInfoService;
import com.peng.tingshu.vo.order.OrderPageVo;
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

    @GetMapping("/findUserPage/{userId}/{page}/{limit}")
    Result<OrderPageVo> findUserPage(@PathVariable(value = "userId") Long userId,
                                     @PathVariable(value = "page") Long page,
                                     @PathVariable(value = "limit") Long limit) {
        IPage<OrderInfo> pageParam = new Page<>(page, limit);
        IPage<OrderInfo> result = orderInfoService.findUserPage(pageParam, userId);
        OrderPageVo vo = new OrderPageVo();
        vo.setRecords(result.getRecords());
        vo.setTotal(result.getTotal());
        vo.setCurrent(result.getCurrent());
        vo.setSize(result.getSize());
        return Result.ok(vo);
    }

}
