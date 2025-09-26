package com.peng.tingshu.order.adapter.impl;


import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.peng.tingshu.account.client.UserAccountFeignClient;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.rabbit.constant.MqConst;
import com.peng.tingshu.common.rabbit.service.RabbitService;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.result.ResultCodeEnum;
import com.peng.tingshu.model.order.LocalMsg;
import com.peng.tingshu.order.adapter.PayWay;
import com.peng.tingshu.order.mapper.LocalMsgMapper;
import com.peng.tingshu.order.mapper.OrderDerateMapper;
import com.peng.tingshu.order.service.OrderInfoService;
import com.peng.tingshu.vo.account.AccountLockResultVo;
import com.peng.tingshu.vo.account.AccountLockVo;
import com.peng.tingshu.vo.order.OrderInfoVo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * Author:huzhongkui
 * Date: 2025-03-28 星期五 10:48:19
 * Description 零钱支付逻辑
 */
@Service
public class RechargePayWayImpl implements PayWay {

    @Autowired
    private OrderInfoService orderInfoService;
    @Autowired
    private RabbitService rabbitService;
    @Autowired
    private UserAccountFeignClient userAccountFeignClient;
    @Autowired
    private OrderDerateMapper orderDerateMapper;
    @Autowired
    private LocalMsgMapper localMsgMapper;
    @Autowired
    private StringRedisTemplate redisTemplate;

    String unLockCacheKey = "";
    String minusCacheKey = "";
    /**
     * 定时任务  让发消息给解锁队列一直进行下去。只有等下游说我解锁成功了，定时任务就不发了。
     */
    @Scheduled(fixedDelay = 1000 * 60)
    public void scanLocalMsgAndRetryMsg() {

        // 1.查询本地消息表
        LambdaQueryWrapper<LocalMsg> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(LocalMsg::getStatus, 0);
        // 2.获取到消息没有修改的订单编号
        List<LocalMsg> localMsgs = localMsgMapper.selectList(wrapper);
        for (LocalMsg localMsg : localMsgs) {
            // 3.发送检索消息状态是0的消息 选择发送
            String unLockStr = redisTemplate.opsForValue().get(unLockCacheKey);
            if (!StringUtils.isEmpty(unLockStr)) {
                rabbitService.sendMessage(MqConst.EXCHANGE_ACCOUNT, MqConst.ROUTING_ACCOUNT_UNLOCK, localMsg.getMsgContent());
            }
            String minusStr = redisTemplate.opsForValue().get(minusCacheKey);
            if (!StringUtils.isEmpty(minusStr)) {
                rabbitService.sendMessage(MqConst.EXCHANGE_ACCOUNT, MqConst.ROUTING_ACCOUNT_MINUS, localMsg.getMsgContent());
            }
        }

    }

    @Override
    public boolean isSupport(String payWay) {
        return "1103".equals(payWay);
    }

    @Override
    public void dealPayWay(OrderInfoVo orderInfoVo, Long userId, String orderNo) {
        // 零钱支付逻辑

        // 1.检查零钱是否充足（并且锁定余额）
        // 如果零钱充足 才保存订单相关信息
        // 如果零钱不充足 不用保存订单相关信息
        // 远程调用账户微服务  对于锁定余额 只能用rpc，不能用消息队列
        AccountLockVo accountLockVo = prePareUserAccountVo(orderNo, userId, orderInfoVo);
        Result<AccountLockResultVo> lockResultVo = userAccountFeignClient.checkAndLockAmount(accountLockVo); // 锁余额的作用
        if (lockResultVo.getCode() != 200) {
            throw new GuiguException(ResultCodeEnum.ACCOUNT_LOCK_ERROR);
        }

        try {
            // 2.1 初始化本地消息表
            initLocalMsg(orderNo);
            // 2.2 保存订单信息
            orderInfoService.saveOrderInfo(orderInfoVo, userId, orderNo);
            // 3.解锁以及真正的扣减余额（total_amount以及lock_amount）
            // rpc和发消息都可以
            rabbitService.sendMessage(MqConst.EXCHANGE_ACCOUNT, MqConst.ROUTING_ACCOUNT_MINUS, orderNo);
            // 4.处理【零钱】支付成功之后的事情
            orderInfoService.PaySuccess(userId, orderNo);
        } catch (GuiguException e) {
            // 反向修改账户微服务下的user_account库对应的表 lock_amount和avliable_amount)
            // PRC  OR  发消息
//            rabbitService.sendMessage(MqConst.EXCHANGE_ACCOUNT, MqConst.ROUTING_ACCOUNT_UNLOCK, orderNo);
//            unLockCacheKey = "unlock:fail:flag" + orderNo;
//            redisTemplate.opsForValue().set(unLockCacheKey, "1");
            throw new GuiguException(201, "订单数据库的操作出现了异常");
        } catch (Exception e) {
            rabbitService.sendMessage(MqConst.EXCHANGE_ACCOUNT, MqConst.ROUTING_ACCOUNT_MINUS, orderNo);
            minusCacheKey = "minus:fail:flag" + orderNo;
            redisTemplate.opsForValue().set(minusCacheKey, "1");
        }
    }

    private void initLocalMsg(String orderNo) {
        LocalMsg localMsg = new LocalMsg();
        localMsg.setMsgContent(orderNo);
        localMsg.setStatus(0);
        localMsgMapper.insert(localMsg);
    }

    private AccountLockVo prePareUserAccountVo(String orderNo, Long userId, OrderInfoVo orderInfoVo) {

        AccountLockVo accountLockVo = new AccountLockVo();
        accountLockVo.setOrderNo(orderNo);
        accountLockVo.setUserId(userId);
        accountLockVo.setAmount(orderInfoVo.getOrderAmount()); // 实际购买商品要花的钱
        accountLockVo.setContent(orderInfoVo.getOrderDetailVoList().get(0).getItemName());
        return accountLockVo;

    }
}
