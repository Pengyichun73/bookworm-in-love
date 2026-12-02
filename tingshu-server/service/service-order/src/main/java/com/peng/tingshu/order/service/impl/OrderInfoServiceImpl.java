package com.peng.tingshu.order.service.impl;

import com.alibaba.fastjson.JSONObject;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.google.common.collect.Lists;
import com.peng.tingshu.album.client.AlbumInfoFeignClient;
import com.peng.tingshu.album.client.TrackInfoFeignClient;
import com.peng.tingshu.common.constant.SystemConstant;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.rabbit.constant.MqConst;
import com.peng.tingshu.common.rabbit.service.RabbitService;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.common.util.MD5;
import com.peng.tingshu.model.album.AlbumInfo;
import com.peng.tingshu.model.album.TrackInfo;
import com.peng.tingshu.model.order.OrderDerate;
import com.peng.tingshu.model.order.OrderDetail;
import com.peng.tingshu.model.order.OrderInfo;
import com.peng.tingshu.model.user.UserInfo;
import com.peng.tingshu.model.user.VipServiceConfig;
import com.peng.tingshu.order.adapter.PayWay;
import com.peng.tingshu.order.helper.SignHelper;
import com.peng.tingshu.order.mapper.OrderDerateMapper;
import com.peng.tingshu.order.mapper.OrderDetailMapper;
import com.peng.tingshu.order.mapper.OrderInfoMapper;
import com.peng.tingshu.order.service.OrderInfoService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.peng.tingshu.user.client.UserInfoFeignClient;
import com.peng.tingshu.vo.order.OrderDerateVo;
import com.peng.tingshu.vo.order.OrderDetailVo;
import com.peng.tingshu.vo.order.OrderInfoVo;
import com.peng.tingshu.vo.order.TradeVo;
import com.peng.tingshu.vo.user.UserInfoVo;
import com.peng.tingshu.vo.user.UserPaidRecordVo;
import io.seata.spring.annotation.GlobalTransactional;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.RandomStringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.Assert;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Service
@SuppressWarnings({"unchecked", "rawtypes"})
public class OrderInfoServiceImpl extends ServiceImpl<OrderInfoMapper, OrderInfo> implements OrderInfoService {

    @Autowired
    private OrderInfoMapper orderInfoMapper;
    @Autowired
    private OrderDetailMapper orderDetailMapper;
    @Autowired
    private OrderDerateMapper orderDerateMapper;
    @Autowired
    private StringRedisTemplate redisTemplate;
    @Autowired
    private UserInfoFeignClient userInfoFeignClient;
    @Autowired
    private AlbumInfoFeignClient albumInfoFeignClient;
    @Autowired
    private RabbitService rabbitService;
    @Autowired
    private List<PayWay> payWayService;

    @Override
    public OrderInfoVo trade(TradeVo tradeVo) {

        Long userId = AuthContextHolder.getUserId();

        OrderInfoVo orderInfoVo = new OrderInfoVo();
        // 1. 判断付款的类型 1001-专辑 1002-声音 1003-vip会员
        String itemType = tradeVo.getItemType();
        switch(itemType) {
            case "1001": // 处理专辑
                orderInfoVo = dealItemTypeAlbum(tradeVo, userId);
                break;
            case "1002": // 处理声音
                orderInfoVo = dealItemTypeTrack(tradeVo, userId);
                break;
            case "1003": // 处理vip会员
                orderInfoVo = dealItemTypeVip(tradeVo, userId);
        }

        List<OrderDetailVo> productList = orderInfoVo.getOrderDetailVoList().stream().collect(Collectors.toList());
        if(CollectionUtils.isEmpty(productList)) {
            log.info("当前支付存在问题（存在未支付的订单）");
            return orderInfoVo;
        }

        // 签名设置
        orderInfoVo.setTimestamp(System.currentTimeMillis());
        String sign = SignHelper.getSign(JSONObject.parseObject(JSONObject.toJSONString(orderInfoVo), Map.class));
        orderInfoVo.setSign(sign);

        // 生成订单防重令牌：将商品列表转为字符串后MD5加密，确保唯一性
        String representativeToken = MD5.encrypt(new String(productList + ""));
        // 构建Redis防重键：用户ID + 商品令牌，用于防止重复提交订单
        String orderRepeatSubmitKey = userId + ":" + representativeToken;  // 有代表性（代表买的商品内容）
        // 将防重键存入Redis，设置值为"1"（1表示存在，用于后续校验）
        redisTemplate.opsForValue().set(orderRepeatSubmitKey, "1");

        return orderInfoVo;

        // orderInfoVo--- originalAmount:100
        // Map（originalAmount:100）
        // 100 | "peng123"--->md5--->"123456789"
    }

    /**
     * 处理专辑购买结算逻辑
     * 1. 幂等性校验：检查用户是否已购买过该专辑
     * 2. 计算折扣金额：根据用户VIP状态获取专辑折扣率
     * 3. 金额计算规则：
     *    - 原始金额 = 专辑价格
     *    - 实际金额 = 原价 × 折扣 ÷ 10（7折场景下为原价×0.7）
     *    - 优惠金额 = 原价 - 实际金额
     * 4. 构建订单明细时会使用折扣后的单价
     */
    private OrderInfoVo dealItemTypeAlbum(TradeVo tradeVo, Long userId) {

        // 1. 创造结算页对象
        OrderInfoVo orderInfoVo = new OrderInfoVo();
        Long itemId = tradeVo.getItemId();

        // 1.1 查询要购买的该专辑是否已经支付过（幂等性校验）
        Result<Boolean> userPaidAlbum = userInfoFeignClient.getUserPaidAlbum(userId, itemId);
        Boolean data = userPaidAlbum.getData();
        if(data == null){
            throw new GuiguException(201, "远程调用用户微服务获取用户是否购买过专辑失败");
        }
        if(data){
            log.info("当前专辑已经购买过，请勿重复购买");
            List<Long> exitItemIds = new ArrayList<>();
            exitItemIds.add(itemId);
            orderInfoVo.setExitItemIdList(exitItemIds);
            orderInfoVo.setOrderDetailVoList(new ArrayList<>());
            return orderInfoVo;
        }

        // 2. 给结算页对象赋值
//        10：生成10位长度的字符串 false：不包含字母 true：只包含数字
        String tradeNo = RandomStringUtils.random(10, false, true);
        orderInfoVo.setTradeNo(tradeNo);
        orderInfoVo.setPayWay(""); // 支付方式不知道
        orderInfoVo.setItemType(tradeVo.getItemType());

        // 2.1 远程查询专辑对象
        Result<AlbumInfo> albumInfoAndAttrValue = albumInfoFeignClient.getAlbumInfoAndAttrValue(itemId);
        AlbumInfo albumInfoData = albumInfoAndAttrValue.getData();
        if(albumInfoData == null){
            throw new GuiguException(201, "远程调用专辑微服务获取专辑信息失败");
        }

        // 2.2 远程查询用户信息 判断vip用户的折扣力度
        Result<UserInfoVo> userInfo = userInfoFeignClient.getUserInfo(userId);
        UserInfoVo userInfoData = userInfo.getData();
        Assert.notNull(userInfoData, "远程查询用户微服务获取用户信息失败");
        Integer isVip = userInfoData.getIsVip();

        // 2.3获取折扣力度
        BigDecimal discount = new BigDecimal("0.00");
        // vip
        // @Schema(description = "0.1-9.9  不打折 -1")
        if(isVip == 1){
            discount = albumInfoData.getVipDiscount();
        } else{
            discount = albumInfoData.getDiscount();
        }
        if(discount.intValue() == -1) { // 不打折
            discount = new BigDecimal("10.00");
        }

        // 2.4 原始金额
        BigDecimal originalPrice = albumInfoData.getPrice(); // 专辑的原始价格

        // 设置金额精度：保留2位小数，使用银行家舍入模式（四舍五入）
        orderInfoVo.setOriginalAmount(originalPrice.setScale(2, RoundingMode.HALF_UP));// 原始金额

        // 2.5 实际金额计算：原价 × 折扣 ÷ 10（折扣7表示7折）
        BigDecimal orderAmount = originalPrice.multiply(discount)
                .divide(new BigDecimal(10), 2, RoundingMode.HALF_UP);
        orderInfoVo.setOrderAmount(orderAmount);  // 设置实际金额

        // 2.6 优惠金额计算：原价 - 实际金额
        BigDecimal derateAmount = originalPrice.subtract(orderAmount).setScale(2, RoundingMode.HALF_UP);
        orderInfoVo.setDerateAmount(derateAmount);// 设置优惠金额

        // 2.7 构建订单详情明细
        List<OrderDetailVo> orderDetailVos = new ArrayList<>();
        OrderDetailVo orderDetailVo = new OrderDetailVo();
        orderDetailVo.setItemId(itemId); // 专辑id
        orderDetailVo.setItemName(albumInfoData.getAlbumTitle()); // 专辑名称
        orderDetailVo.setItemUrl(albumInfoData.getCoverUrl()); // 专辑封面
        orderDetailVo.setItemPrice(originalPrice.setScale(2, RoundingMode.HALF_UP));// 专辑原价
        orderDetailVos.add(orderDetailVo);
        orderInfoVo.setOrderDetailVoList(orderDetailVos);

        // 2.8 构建订单减免明细
        List<OrderDerateVo> orderDerateVos = new ArrayList<>();
        OrderDerateVo orderDerateVo = new OrderDerateVo();
        orderDerateVo.setDerateType("1405"); // 减免类型 专辑减免
        orderDerateVo.setDerateAmount(derateAmount);
        orderDerateVo.setRemarks("专辑打折了");
        orderDerateVos.add(orderDerateVo);
        orderInfoVo.setOrderDerateVoList(orderDerateVos);

        // 2.9 设置时间戳
        orderInfoVo.setTimestamp(System.currentTimeMillis());

        return orderInfoVo;
    }
    /**
     * 处理单集/多集声音购买结算逻辑
     * 1. 前置过滤：展示时已过滤已购买声音，此处不做重复校验
     * 2. 幂等性校验：检查用户是否有未支付的相同声音订单
     * 3. 金额规则：
     *    - 使用专辑设定的单集原价
     *    - 无任何折扣优惠
     *    - 总金额 = 单集价格 × 购买集数
     * 4. 订单明细中每条记录对应一集声音的原价
     */
    private OrderInfoVo dealItemTypeTrack(TradeVo tradeVo, Long userId) {

        // tradeVo 提供参数 1. itemType 2. itemId 3. trackCount购买多少集
        OrderInfoVo orderInfoVo = new OrderInfoVo();

        // 0.该声音是否支付过（一定是没有支付过）在分集展示声音的时候 已经将买过的声音过滤掉了（幂等性不用在做了）

        // 1.查询要买那些声音
        Long trackId = tradeVo.getItemId();  // 当前声音id
        Integer trackCount = tradeVo.getTrackCount();

        // 1.1 查询声音对象
        Result<TrackInfo> trackInfoResult = albumInfoFeignClient.getTrackInfoByTrackId(trackId);
        TrackInfo trackInfoResultData = trackInfoResult.getData();
        if(trackInfoResultData == null){
            throw new GuiguException(201, "远程调用专辑微服务获取声音信息失败");
        }

        // 1.2 查询专辑对象
        Long albumId = trackInfoResultData.getAlbumId();
        Result<AlbumInfo> albumInfoAndAttrValue = albumInfoFeignClient.getAlbumInfoAndAttrValue(albumId);
        AlbumInfo albumInfo = albumInfoAndAttrValue.getData();
        if (albumInfo == null) {
            throw new GuiguException(201, "该声音对应的专辑不存在");
        }

        // 1.3 查询指定集数的声音列表
        Result<List<TrackInfo>> trackListByCurrentTrackId = albumInfoFeignClient.getUnPurchasedTrackListByCurrentTrackId(userId, trackId, trackCount);
        List<TrackInfo> trackIdData = trackListByCurrentTrackId.getData();
        if (CollectionUtils.isEmpty(trackIdData)) {
            throw new GuiguException(201, "远程查询专辑微服务获取指定集数的声音失败");
        }

        // 2.该声音是否下单但是未支付（幂等性要做）
        // 2.1 查询该用户当前未付款的订单
        List<Long> submitAndUnPaidTrackIds = orderInfoMapper.getItemTypeTrackIsPadding(userId, tradeVo.getItemType());
        // 2.2 过滤掉可正常支付的声音订单
        List<TrackInfo> trackInfoList = trackIdData.stream().filter(trackInfo -> submitAndUnPaidTrackIds.contains(trackInfo.getId())).toList();
        // trackInfoList中如果有数据 说明该用户对于该声音已经有一个未支付的订单，需要返回fail
        if(CollectionUtils.isEmpty(trackInfoList)){
            // 3. orderInfoVo 赋值
            String tradeNo = org.apache.commons.lang3.RandomStringUtils.random(10, false, true);
            orderInfoVo.setTradeNo(tradeNo);
            orderInfoVo.setPayWay("");
            orderInfoVo.setItemType(tradeVo.getItemType());
            BigDecimal price = albumInfo.getPrice(); // 单集声音的价格
            BigDecimal originalAmount = trackCount == 0 ? price : price.multiply(new BigDecimal(trackCount));
            orderInfoVo.setOriginalAmount(originalAmount.setScale(2, RoundingMode.HALF_UP));// 原始金额
            orderInfoVo.setDerateAmount(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)); // 优惠金额  (声音没有优惠)
            orderInfoVo.setOrderAmount(originalAmount.setScale(2, RoundingMode.HALF_UP));

            // 3.1 构建并封装订单详情明细
            List<OrderDetailVo> orderDetailVos = new ArrayList<>();
            for (TrackInfo trackInfo : trackIdData) {
                OrderDetailVo orderDetailVo = new OrderDetailVo();
                orderDetailVo.setItemId(trackInfo.getId());
                orderDetailVo.setItemName(trackInfo.getTrackTitle());
                orderDetailVo.setItemUrl(trackInfo.getCoverUrl());
                orderDetailVo.setItemPrice(price.round(new MathContext(2, RoundingMode.HALF_UP)));// 每一集声音价格
                orderDetailVos.add(orderDetailVo);
            }
            orderInfoVo.setOrderDetailVoList(orderDetailVos);

            // 3.2 封装结算减免数据（声音无减免数据）
            orderInfoVo.setOrderDerateVoList(Lists.newArrayList());
        } else {
            List<Long> exitTrackIds = new ArrayList<>();
            for (TrackInfo trackInfo : trackInfoList) {
                exitTrackIds.add(trackInfo.getId());
            }
            // 设置当前用户存在的未支付订单ID列表
            orderInfoVo.setExitItemIdList(exitTrackIds);
            orderInfoVo.setOrderDetailVoList(new ArrayList<>());
            log.error("该声音已下单，请勿重复购买！");
            return orderInfoVo;
        }

        // 签名设置
        orderInfoVo.setTimestamp(System.currentTimeMillis());

        return orderInfoVo;
    }
    /**
     * 处理VIP套餐购买结算逻辑
     * 1. 幂等性校验：检查用户是否有未支付的相同套餐订单
     * 2. 金额规则：
     *    - 使用套餐预设的原价和折扣价
     *    - 实际金额 = 套餐折扣价
     *    - 优惠金额 = 原价 - 折扣价
     * 3. 订单明细中记录的是套餐的最终折扣价
     * 4. 每个套餐ID对应一个独立的商品条目
     */
    private OrderInfoVo dealItemTypeVip(TradeVo tradeVo, Long userId) {
        // 1.构建结算页对象
        OrderInfoVo orderInfoVo = new OrderInfoVo();

        // 2.1.校验 某一个套餐是否支付过（不用做）

        // 2.2 校验 某一个套餐是否下单未支付（要做） 如果用户下单了某一个套餐 但是还未支付 接着该用户在次点击购买该套餐，提示当前用户该套餐已下单，准备支付 请勿在次提交。
        Long count = orderInfoMapper.getItemTypeAlbumAndVipIsPadding(userId, tradeVo.getItemType(), tradeVo.getItemId());
        if(count > 0){
            log.info("当前套餐已存在一个未支付的订单");
            List<Long> exitItemIds = new ArrayList<>();
            exitItemIds.add(tradeVo.getItemId());
            orderInfoVo.setExitItemIdList(exitItemIds);
            orderInfoVo.setOrderDetailVoList(new ArrayList<>());
            return orderInfoVo;
        }
        String tradeNo = RandomStringUtils.random(10, false, true);
        orderInfoVo.setTradeNo(tradeNo);
        orderInfoVo.setPayWay("");
        orderInfoVo.setItemType(tradeVo.getItemType());

        // 3. 获取vip信息（id：1 一个月会员 原价：20 折后：15、id：2...），处理金额
        Result<VipServiceConfig> vipServiceConfigResult = userInfoFeignClient.getVipConfigById(tradeVo.getItemId());
        VipServiceConfig serviceConfigResultData = vipServiceConfigResult.getData();
        Assert.notNull(serviceConfigResultData, "远程查询用户微服务获取套餐信息失败");
        BigDecimal originalAmount = serviceConfigResultData.getPrice(); // 获取套餐原始金额
        BigDecimal discountPrice = serviceConfigResultData.getDiscountPrice(); // 获取套餐优惠金额
        orderInfoVo.setOriginalAmount(originalAmount.setScale(2, RoundingMode.HALF_UP)); // 原始金额
        orderInfoVo.setDerateAmount(originalAmount.subtract(discountPrice).setScale(2, RoundingMode.HALF_UP)); // 优惠掉多少金额
        orderInfoVo.setOrderAmount(discountPrice.setScale(2, RoundingMode.HALF_UP)); // 实际金额

        // 4. 构建详情订单表
        List<OrderDetailVo> orderDetailVos = new ArrayList<>();
        OrderDetailVo orderDetailVo = new OrderDetailVo();
        orderDetailVo.setItemId(tradeVo.getItemId());
        orderDetailVo.setItemName(serviceConfigResultData.getName());
        orderDetailVo.setItemUrl(serviceConfigResultData.getImageUrl());
        orderDetailVo.setItemPrice(originalAmount.setScale(2, RoundingMode.HALF_UP)); // 使用原价
        orderDetailVos.add(orderDetailVo);
        orderInfoVo.setOrderDetailVoList(orderDetailVos);

        // 5. 构建优惠订单表
        List<OrderDerateVo> orderDerateVos = new ArrayList<>();
        OrderDerateVo orderDerateVo = new OrderDerateVo();
        orderDerateVo.setDerateType("1406");
        orderDerateVo.setDerateAmount(originalAmount.subtract(discountPrice).setScale(2, RoundingMode.HALF_UP));
        orderDerateVo.setRemarks("vip套餐优惠");
        orderDerateVos.add(orderDerateVo);
        orderInfoVo.setOrderDerateVoList(orderDerateVos);

        orderInfoVo.setTimestamp(System.currentTimeMillis());

        return orderInfoVo;
    }

    @GlobalTransactional(name="sumbitOrder",rollbackFor=Exception.class)
    @Override
    public Map<String, Object> submitOrder(OrderInfoVo orderInfoVo) {

        // think--->1.将前端提交的数据 保存到tingshu_order库下的三种表  2.生成订单编号 3.支付方法的判断【零钱支付 微信支付】  4.将订单编号返回

        // 1.做提交订单的校验
        // 1.1 基础数据的校验---spring做好了。
        // 1.2 业务层的校验
        // a)验证订单信息的完整性
        // b)验证订单信息的时效性--主要保证订单尽可能小的被篡改的风险
        // c)重复提交的校验
        // d)非法请求的校验
        // e)请求次数限制的校验
        // e)请求的ip做地域的校验
        // f)请求ip做黑白名单校验
        // g)在窗口期做请求速率的限制
        // .....

        // 1.业务层的校验
        // 1.1 校验请求的非法性。
        String tradeNo = orderInfoVo.getTradeNo();
        if(StringUtils.isEmpty(tradeNo)){
            throw new GuiguException(201, "非法请求");
        }
        // 1.2 校验订单信息的完整性以及时效性
        Map signMap = JSONObject.parseObject(JSONObject.toJSONString(orderInfoVo), Map.class);
        // 之前创建订单的时候设定的支付方式为 ""
        signMap.put("payWay", "");
        SignHelper.checkSign(signMap); // 先在做一次新签名---接着获取之前的签名---最后对比这两个签名是否相等，如果相等代表没有被篡改过 如果不相等 一定被篡改过

        // 1.3 订单重复提交的校验（之前创建订单时已经在Redis为当前订单上锁） 
        //  第一次提交订单之后，未看见后续的动作（1、网络原因 2.接口的并发高，处理慢） 但是你误以为失败或者以为没点上 接着又点击一次。【这就导致了重复提交】
        //  解决办法：对于同一个请求来说，不管调用多少次，数据都要是一致的,产生的结果是符合预期的。
        //  接口幂等性保证：方案：各种锁机制（分布式锁 本地锁） MySQL的唯一索引+防重表+本地事务  Redis+Token(最多)

        Long userId = AuthContextHolder.getUserId();
        List<OrderDetailVo> productList = orderInfoVo.getOrderDetailVoList().stream().collect(Collectors.toList());
        String representativeToken = MD5.encrypt(new String(productList + ""));
        String orderRepeatSubmitKey = userId + ":" + representativeToken;
//        String luaScript = "if redis.call(\"exists\",KEYS[1])\n" + "then\n" + "    return redis.call(\"del\",KEYS[1])\n" + "else\n" + "    return 0\n" + "end";
//        Long execute = redisTemplate.execute(new DefaultRedisScript<Long>(luaScript, Long.class), Arrays.asList(orderRepeatSubmitKey));
//        if (execute == 0) {
//            throw new GuiguException(201, "订单重复提交");
//        }

        Long increment = redisTemplate.opsForValue().increment(orderRepeatSubmitKey);
        if (increment > 2) {
            throw new GuiguException(201, "订单重复提交");
        }

        // 根据订单编号查询数据库判断订单是否重复了  TODO(查询数据库)

        // 2.生成支付订单编号
        String orderNo = RandomStringUtils.random(12, true, true);

        // 3 .保存订单信息(核心代码)
        // 3.判断支付方式
        // if  else if else...优化  优化方式1：使用swtich case. 优化2：适配器模式
        String payWay = orderInfoVo.getPayWay();
//        if ("1101".equals(payWay)) {
//            // 微信处理逻辑
//        } else if ("1102".equals(payWay)) {
//            // 支付宝处理逻辑
//        } else {
//            // 零钱支付方式
//        }
        // 适配器方式 1101微信 1102支付宝 1103-余额支付
        for (PayWay way : payWayService) {
            if (way.isSupport(payWay)) {
                way.dealPayWay(orderInfoVo, userId, orderNo);
            }
        }

        // 5.支付订单编号返回
        Map<String, Object> map = new HashMap<>();
        map.put("orderNo", orderNo);
        redisTemplate.delete(orderRepeatSubmitKey);
        return map;
    }


    @Transactional(rollbackFor = Exception.class)
    @Override
    public OrderInfo saveOrderInfo(OrderInfoVo orderInfoVo, Long userId, String orderNo) {
        OrderInfo orderInfo = null;

        try {
            // 1.保存订单基本信息
            orderInfo = saveOrderBasicInfo(orderInfoVo, userId, orderNo);

            // 2.保存订单详情【一定会有】
            saveOrderDetail(orderInfo.getId(), orderInfoVo);

            // 3.保存订单减免【声音不减免  专辑和vip减免】
            saveOrderDerate(orderInfo.getId(), orderInfoVo);

            // 测试seata
            int i = 1 / 0;
        } catch (Exception e) {
            throw new GuiguException(400, "服务内部解析数据出现了异常");
        }

        return orderInfo;
    }

    // 保存订单基本信息
    private OrderInfo saveOrderBasicInfo(OrderInfoVo orderInfoVo, Long userId, String orderNo) {

        OrderInfo orderInfo = new OrderInfo();
        orderInfo.setUserId(userId);
        orderInfo.setOrderTitle(orderInfoVo.getOrderDetailVoList().get(0).getItemName());
        orderInfo.setOrderNo(orderNo);
        orderInfo.setOrderStatus(SystemConstant.ORDER_STATUS_UNPAID);
        orderInfo.setOrderAmount(orderInfoVo.getOriginalAmount());
        orderInfo.setDerateAmount(orderInfoVo.getDerateAmount());
        orderInfo.setOrderAmount(orderInfoVo.getOrderAmount());
        orderInfo.setItemType(orderInfoVo.getItemType());
        orderInfo.setPayWay(orderInfoVo.getPayWay());

        orderInfoMapper.insert(orderInfo);

        return orderInfo;
    }
    // 保存订单详情【一定会有】
    private void saveOrderDetail(Long orderId, OrderInfoVo orderInfoVo) {
        orderInfoVo.getOrderDetailVoList().forEach(orderDetailVo -> {
           OrderDetail orderDetail = new OrderDetail();
            orderDetail.setOrderId(orderId);
            orderDetail.setItemId(orderDetailVo.getItemId());
            orderDetail.setItemName(orderDetailVo.getItemName());
            orderDetail.setItemUrl(orderDetailVo.getItemUrl());
            orderDetail.setItemPrice(orderDetailVo.getItemPrice());
            orderDetailMapper.insert(orderDetail);
        });
    }
    // 保存订单减免信息【声音不减免  专辑和vip减免】
    private void saveOrderDerate(Long orderId, OrderInfoVo orderInfoVo) {
        orderInfoVo.getOrderDerateVoList().forEach(orderDetailVo -> {
            OrderDerate orderDerate = new OrderDerate();
            orderDerate.setOrderId(orderId);
            orderDerate.setDerateType(orderDetailVo.getDerateType());
            orderDerate.setDerateAmount(orderDetailVo.getDerateAmount());
            orderDerate.setRemarks(orderDetailVo.getRemarks());
            orderDerateMapper.insert(orderDerate);
        });
    }

    @Override
    @com.peng.tingshu.common.trace.AuditLog(action = "ORDER_PAY_PROCESS", resourceType = "order", resourceId = "#p1", actorId = "#p0")
    public void PaySuccess(Long userId, String orderNo) {

        // 1.修改订单的状态为已支付（1.1 判断订单状态 1.2 修改订单状态）
        int count = orderInfoMapper.updateOrderStatus(userId, orderNo);
        if(count > 0){
            log.error("修改订单成功");
        } else {
            log.error("修改订单成失败");
        }

        // 2.向tingshu_user库中的相关表中插入流水记录（user_paid_album user_paid_track user_vip_service）
        UserPaidRecordVo userPaidRecordVo = prepareUserPaidRecord(orderNo, userId);
        rabbitService.sendMessage(MqConst.EXCHANGE_USER, MqConst.ROUTING_USER_PAY_RECORD, JSONObject.toJSONString(userPaidRecordVo));

        JSONObject jsonObject = new JSONObject();
        jsonObject.put("orderNo", orderNo);
        jsonObject.put("userId", userId);
        // 3.修改titngshu_album库中的album_stat的购买量[MySQL]
        rabbitService.sendMessage(MqConst.EXCHANGE_ALBUM, MqConst.ROUTING_ALBUM_STAT_UPDATE, jsonObject.toJSONString());

        // 4.修改album_info索引库的的专辑的购买量[ES]
        rabbitService.sendMessage(MqConst.EXCHANGE_ES_ALBUM_STAT, MqConst.ROUTING_ES_ALBUM_STAT, jsonObject.toJSONString());

    }

    private UserPaidRecordVo prepareUserPaidRecord(String orderNo, Long userId) {
        UserPaidRecordVo userPaidRecordVo = new UserPaidRecordVo();
        userPaidRecordVo.setOrderNo(orderNo);
        userPaidRecordVo.setUserId(userId);

        OrderInfo orderInfo = getOrderInfo(orderNo, userId);
        userPaidRecordVo.setItemType(orderInfo.getItemType()); // 付款项类型
        List<Long> itemIdList = orderInfo.getOrderDetailList().stream().map(OrderDetail::getItemId).collect(Collectors.toList());
        userPaidRecordVo.setItemIdList(itemIdList);

        return userPaidRecordVo;
    }

    @Override
    public OrderInfo getOrderInfo(String orderNo, Long userId) {

        // 1.根据订单编号查询订单基本信息
        LambdaQueryWrapper<OrderInfo> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(OrderInfo::getOrderNo, orderNo);
        wrapper.eq(OrderInfo::getUserId, userId);
        OrderInfo orderInfo = orderInfoMapper.selectOne(wrapper);

        // 2.封装订单的详情数据
        List<OrderDetail> orderDetailList = orderDetailMapper.selectList(new LambdaQueryWrapper<OrderDetail>().eq(OrderDetail::getOrderId, orderInfo.getId()));
        orderInfo.setOrderDetailList(orderDetailList);
        // 3.封装订单的减免数据
        List<OrderDerate> orderDerateList = orderDerateMapper.selectList(new LambdaQueryWrapper<OrderDerate>().eq(OrderDerate::getOrderId, orderInfo.getId()));
        orderInfo.setOrderDerateList(orderDerateList);
        // 4.封装订单的状态名字（前端）
        String orderInfoStatus = orderInfo.getOrderStatus();
        String orderInfoStatusName = getOrderInfoStatusName(orderInfoStatus);
        orderInfo.setOrderStatusName(orderInfoStatusName);

        // 5.封装订单的支付名字（前端）
        String orderInfoPayWay = orderInfo.getPayWay();
        String orderInfoPayWayName = getOrderInfoPayWayName(orderInfoPayWay);
        orderInfo.setPayWayName(orderInfoPayWayName);
        return orderInfo;
    }

    private String getOrderInfoPayWayName(String orderInfoPayWay) {

        String orderInfoPayWayName = "";

        switch (orderInfoPayWay) {
            case "1101": //微信支付
                orderInfoPayWayName = "微信支付";
                break;
            case "1102": // 支付宝支付
                orderInfoPayWayName = "支付宝支付";
                break;
            case "1103": // 账户余额支付
                orderInfoPayWayName = "账户余额支付";
        }
        return orderInfoPayWayName;

    }

    private String getOrderInfoStatusName(String orderInfoStatus) {

        String orderInfoStatusName = "";

        switch (orderInfoStatus) {
            case "0901": // 未支付
                orderInfoStatusName = "未支付";
                break;
            case "0902": // 已支付
                orderInfoStatusName = "已支付";
                break;
            case "0903": // 已关闭
                orderInfoStatusName = "已关闭";
        }
        return orderInfoStatusName;
    }

    @Override
    public IPage<OrderInfo> findUserPage(IPage<OrderInfo> orderInfoPage, Long userId) {
        LambdaQueryWrapper<OrderInfo> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(OrderInfo::getUserId, userId);
        wrapper.orderByDesc(OrderInfo::getUpdateTime);
        wrapper.eq(OrderInfo::getIsDeleted,0);
        IPage<OrderInfo> orderInfoIPage = this.page(orderInfoPage, wrapper);

        orderInfoIPage.getRecords().forEach(orderInfo -> {

            // 封装订单的状态名字（前端）
            String orderInfoStatusName = getOrderInfoStatusName(orderInfo.getOrderStatus());
            orderInfo.setOrderStatusName(orderInfoStatusName);
            // 封装订单的支付名字（前端）
            String orderInfoPayWayName = getOrderInfoPayWayName(orderInfo.getPayWay());
            orderInfo.setPayWayName(orderInfoPayWayName);

            // 封装订单的详情数据
            LambdaQueryWrapper<OrderDetail> wrapper1 = new LambdaQueryWrapper<>();
            wrapper1.eq(OrderDetail::getOrderId, orderInfo.getId());
            orderInfo.setOrderDetailList(orderDetailMapper.selectList(wrapper1));

            // 封装订单的减免数据
            LambdaQueryWrapper<OrderDerate> wrapper2 = new LambdaQueryWrapper<>();
            wrapper2.eq(OrderDerate::getOrderId, orderInfo.getId());
            orderInfo.setOrderDerateList(orderDerateMapper.selectList(wrapper2));

        });

        return orderInfoPage;
    }
}
