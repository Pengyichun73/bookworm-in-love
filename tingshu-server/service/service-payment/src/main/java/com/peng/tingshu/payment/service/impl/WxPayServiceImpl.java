package com.peng.tingshu.payment.service.impl;

import com.alibaba.fastjson.JSONObject;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.rabbit.constant.MqConst;
import com.peng.tingshu.common.rabbit.service.RabbitService;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.model.order.OrderDerate;
import com.peng.tingshu.model.order.OrderDetail;
import com.peng.tingshu.model.order.OrderInfo;
import com.peng.tingshu.model.payment.PaymentInfo;
import com.peng.tingshu.payment.config.WxPayV3Config;
import com.peng.tingshu.payment.mapper.PaymentInfoMapper;
import com.peng.tingshu.payment.service.PaymentInfoService;
import com.peng.tingshu.payment.service.WxPayService;
import com.peng.tingshu.user.client.UserInfoFeignClient;
import com.peng.tingshu.vo.user.UserInfoVo;
import com.peng.tingshu.vo.user.UserPaidRecordVo;
import com.wechat.pay.java.core.RSAAutoCertificateConfig;
import com.wechat.pay.java.core.exception.ServiceException;
import com.wechat.pay.java.service.payments.jsapi.JsapiServiceExtension;
import com.wechat.pay.java.service.payments.jsapi.model.*;
import com.wechat.pay.java.service.payments.model.Transaction;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.Assert;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Service
@Slf4j
public class WxPayServiceImpl implements WxPayService {

	@Autowired
	private PaymentInfoService paymentInfoService;
	@Autowired
	private UserInfoFeignClient userInfoFeignClient;
	@Autowired
	private WxPayV3Config wxPayV3Config;
	@Autowired
	private PaymentInfoMapper paymentInfoMapper;
	@Autowired
	private StringRedisTemplate redisTemplate;
	@Autowired
	private RabbitService rabbitService;


	@Override
	public Map<String, Object> createJsapi(String wxPayItemType, String orderNo) {

		RSAAutoCertificateConfig config = wxPayV3Config.getConfig();
		// 0.payment_info表中插入订单支付流水
		PaymentInfo paymentInfo = paymentInfoService.savePaymentInfo(wxPayItemType, orderNo);

		// 1.构建config对象
		// 2.构建service 在利用config对象
		JsapiServiceExtension service = new JsapiServiceExtension.Builder().config(config).build();

		// 3.调用预支付下单接口以及获取微信支付的必要参数
		// // 跟之前下单示例一样，填充预下单参数
		PrepayRequest request = new PrepayRequest();

		// 4.构建请求参数
		Amount amount = new Amount();// 账户对象
		// TODO :生产环境  要根据订单编号去订单数据库中查询这个单的实际金额
		amount.setTotal(1);// 要根据订单编号去订单数据库中查询这个单的实际金额（测试数据 1）
		request.setAmount(amount);  // 购买商品的总金额
		request.setAppid(wxPayV3Config.getAppid());  // appid
		request.setMchid(wxPayV3Config.getMerchantId()); // 商户id
		request.setDescription("买了一个飞机");  // 商品内容  在生成阶段：要根据订单编号去订单数据库中查询这个单的名字（标题）
		request.setNotifyUrl(wxPayV3Config.getNotifyUrl());  // 异步回调地址
		request.setOutTradeNo(orderNo);// 给微信平台的订单编号
		Payer payer = new Payer();  // 构建付款者对象
		Result<UserInfoVo> userInfo = userInfoFeignClient.getUserInfo(AuthContextHolder.getUserId());
		UserInfoVo userInfoData = userInfo.getData();
		Assert.notNull(userInfoData, "用户信息不存在");
//		payer.setOpenid(userInfoData.getWxOpenId()); // 付款者的openId
		payer.setOpenid("odo3j4q2KskkbbW-krfE-cAxUnzU"); // 付款者的openId
		request.setPayer(payer);

		// 5.发起请求 或者微信支付的必要参数
		// response包含了调起支付所需的所有参数，可直接用于前端调起支付
		PrepayWithRequestPaymentResponse response = service.prepayWithRequestPayment(request);

		// 6.解析出来微信支付必要参数
		String packageVal = response.getPackageVal();  // 会话标识
		String timeStamp = response.getTimeStamp();// 时间戳
		String nonceStr = response.getNonceStr(); // 随机字符串
		String signType = response.getSignType(); // 默认RSA,仅支持RSA
		String paySign = response.getPaySign();// 签名算法生成的签名值

		// 7.返回前端
		Map<String, Object> map = new HashMap<String, Object>();
		map.put("timeStamp", timeStamp);
		map.put("nonceStr", nonceStr);
		map.put("package", packageVal);
		map.put("signType", signType);
		map.put("paySign", paySign);

		return map;
	}

	@Override
	public Transaction queryPayStatus(String orderNo, Long userId) {
		Long currentUserId = AuthContextHolder.getUserId();
		if (currentUserId == null) {
			throw new GuiguException(208, "请先登录");
		}
		if (!currentUserId.equals(userId)) {
			throw new GuiguException(403, "无权查询该支付记录");
		}
		if (!StringUtils.hasText(orderNo)) {
			throw new GuiguException(400, "订单号不能为空");
		}
		PaymentInfo paymentInfo = paymentInfoMapper.selectOne(new LambdaQueryWrapper<PaymentInfo>()
				.eq(PaymentInfo::getOrderNo, orderNo)
				.eq(PaymentInfo::getUserId, currentUserId));
		if (paymentInfo == null) {
			throw new GuiguException(404, "支付记录不存在或不可访问");
		}
		if (!"1101".equals(paymentInfo.getPayWay())) {
			throw new GuiguException(400, "该支付记录不是微信支付");
		}
		RSAAutoCertificateConfig config = wxPayV3Config.getConfig();
		try {
			// 1.构建请求对象
			QueryOrderByOutTradeNoRequest queryRequest = new QueryOrderByOutTradeNoRequest();
			queryRequest.setOutTradeNo(orderNo);
			queryRequest.setMchid(wxPayV3Config.getMerchantId());

			// 2.构建service 在利用config对象
			JsapiServiceExtension service = new JsapiServiceExtension.Builder().config(config).build();

			// 3.查询该笔订单支付结果
			Transaction transaction = service.queryOrderByOutTradeNo(queryRequest);

			// 4.返回Transaction对象
			return transaction;
		} catch (ServiceException e) {
			log.error("查询订单支付状态失败：{}", e.getErrorMessage());
			return null;
		}
	}

	@Override
	@com.peng.tingshu.common.trace.AuditLog(action = "PAYMENT_RESULT_PROCESS", resourceType = "order", resourceId = "#p0")
	public void paySuccess(String orderNo, Transaction transaction) {
		//两种情况判断

		// 下商品单支付成功：
		// 2.将order_info中的订单状态修改为已支付
		// 3.像用户支付流水表中插入记录（user_paid_track 或者user_paid_album 或者user_vip_service）
		// 4.修改MySQL中专辑的购买量
		// 5.修改ES中的专辑购买量

		// 充钱成功:
		// 2.将recharge_info中的订单状态修改为已支付
		// 3 4 5 不用做了

		// 1.将payment_info表中的支付状态修改为已支付
		int count = paymentInfoMapper.updatePaymentInfoStatus(orderNo);
		if (count > 0) {
			log.info("修改订单的支付状态成功");
		} else {
			log.error("修改订单的支付状态失败");
		}

		// 2.查询该笔订单的支付类型
		PaymentInfo paymentInfo = paymentInfoMapper.selectOne(new LambdaQueryWrapper<PaymentInfo>().eq(PaymentInfo::getOrderNo, orderNo));
		String paymentType = paymentInfo.getPaymentType();

		// 判断是购买订单还是充值订单（购买订单需要更新相对应的专辑信息，充值订单则是更新）
		String routingKey = "1301".equals(paymentType) ? MqConst.ROUTING_ORDER_PAY_SUCCESS : MqConst.ROUTING_RECHARGE_PAY_SUCCESS;

		// 使用JSON + map封装信息
		// 添加orderNo
		Map<String, String> msgMap = new HashMap<>();
		msgMap.put("orderNo", orderNo);
		// 通过wx那边支付的openid获取userId
		String openid = transaction.getPayer().getOpenid();
		Result<String> userIdResult = userInfoFeignClient.getUserIdByOpenId(openid);
		String userId = userIdResult.getData();
		msgMap.put("userId", userId);

		String repeatQueryStatusKey = "order:pay:query:lock:" + orderNo;
		Boolean aBoolean = redisTemplate.opsForValue().setIfAbsent(repeatQueryStatusKey, "1", 1, TimeUnit.MINUTES);
		if (aBoolean) {
			rabbitService.sendMessage(MqConst.EXCHANGE_ORDER, routingKey, JSONObject.toJSONString(msgMap));
		}
	}


}
