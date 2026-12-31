package com.peng.tingshu.order.api;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.model.order.OrderInfo;
import com.peng.tingshu.order.service.OrderInfoService;
import com.peng.tingshu.vo.order.OrderInfoVo;
import com.peng.tingshu.vo.order.TradeVo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.CollectionUtils;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@Tag(name = "订单管理")
@RestController
@RequestMapping("api/order/orderInfo")
@SuppressWarnings({"unchecked", "rawtypes"})
public class OrderInfoApiController {
    @Autowired
    private com.peng.tingshu.order.service.BalanceCheckoutService balanceCheckout;

    @GetMapping("/balanceStatus/{orderNo}")
    @TingshuLogin
    public Result balanceStatus(@PathVariable String orderNo) {
        return Result.ok(balanceCheckout.status(orderNo, AuthContextHolder.getUserId()));
    }

    @GetMapping("/balanceResult/{tradeNo}")
    @TingshuLogin
    @Operation(summary = "按本人原交易号核对余额订单和权益状态")
    public Result<Map<String, Object>> balanceResult(@PathVariable String tradeNo,
                                                      jakarta.servlet.http.HttpServletResponse response) {
        response.setHeader("Cache-Control", "private, no-store");
        return Result.ok(balanceCheckout.resultByTrade(tradeNo, AuthContextHolder.getUserId()));
    }

	@Autowired
	private OrderInfoService orderInfoService;

	// http://localhost:8500/api/order/orderInfo/trade
	@PostMapping("/trade")
	@TingshuLogin
	@Operation(summary = "对于三种类型的的结算页的展示（专辑支付、声音支付、vip支付）")
	@com.peng.tingshu.common.trace.AuditLog(action = "ORDER_TRADE", resourceType = "order")
	public Result trade(@RequestBody TradeVo tradeVo) {

		OrderInfoVo orderInfoVo = orderInfoService.trade(tradeVo);

		List<Long> exitItemIdList = orderInfoVo.getExitItemIdList();
		// 如果存在未支付的重复订单，将已存在订单的声音ID列表返回前端（提示用户有未支付订单）
		if (!CollectionUtils.isEmpty(exitItemIdList)) {
			Result result = Result.fail(orderInfoVo);
			result.setMessage("1001".equals(tradeVo.getItemType())
					? "该专辑已购买，请返回专辑收听。"
					: "所选声音存在未支付订单，请到我的订单继续处理。");
			return result;
		}

		return Result.ok(orderInfoVo);
	}

	// Request URL: http://192.168.200.1:8500/api/order/orderInfo/submitOrder
	@PostMapping("/submitOrder")
	@TingshuLogin
	@Operation(summary = "提交订单")
	@com.peng.tingshu.common.trace.AuditLog(action = "ORDER_SUBMIT", resourceType = "order", resourceId = "#result.data['orderNo']")
	public Result submitOrder(@RequestBody @Validated OrderInfoVo orderInfoVo) {

		Map<String, Object> orderNoMap = orderInfoService.submitOrder(orderInfoVo);
		return Result.ok(orderNoMap);
	}

	// Request URL: http://192.168.200.1:8500/api/order/orderInfo/getOrderInfo/orderNo
	@GetMapping(value = "/getOrderInfo/{orderNo}")
	@TingshuLogin
	@Operation(summary = "根据订单编号查询订单")
	public Result<OrderInfo> getOrderInfo(@PathVariable(value = "orderNo") String orderNo) {

		OrderInfo orderInfo = orderInfoService.getOrderInfo(orderNo, AuthContextHolder.getUserId());
		return Result.ok(orderInfo);
	}

	// Request URL: http://192.168.200.1:8500/api/order/orderInfo/findUserPage/1/10
	@GetMapping("/findUserPage/{pn}/{pz}")
	@TingshuLogin
	@Operation(summary = "分页查询我的订单")
	public Result findUserPage(@PathVariable(value = "pn") Long pn,
							   @PathVariable(value = "pz") Long pz) {

		IPage<OrderInfo> orderInfoPage = new Page<>(pn, pz);
		orderInfoPage = orderInfoService.findUserPage(orderInfoPage, AuthContextHolder.getUserId());
		return Result.ok(orderInfoPage);

	}
}

