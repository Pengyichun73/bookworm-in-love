package com.peng.tingshu.account.service.impl;

import com.alibaba.fastjson.JSONObject;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Assert;
import com.peng.tingshu.account.mapper.RechargeInfoMapper;
import com.peng.tingshu.account.mapper.UserAccountMapper;
import com.peng.tingshu.account.service.MqOpsService;
import com.peng.tingshu.account.service.UserAccountService;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.model.account.RechargeInfo;
import com.peng.tingshu.model.account.UserAccount;
import com.peng.tingshu.vo.account.AccountLockResultVo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;

/**
 * Author:huzhongkui
 * Date: 2025-03-12 星期三 09:55:20
 * Description:
 */
@Service
@Slf4j
public class MqOpsServiceImpl implements MqOpsService {

    @Autowired
    private UserAccountMapper userAccountMapper;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Autowired
    private UserAccountService userAccountService;

    @Autowired
    private RechargeInfoMapper rechargeInfoMapper;

    @Override
    public void userAccountRegister(String content) {

        try {
            UserAccount userAccount = new UserAccount();
            userAccount.setUserId(Long.parseLong(content));
            int insert = userAccountMapper.insert(userAccount);
            log.info("初始化用户账户：{}", insert > 0 ? "success" : "fail");

        } catch (Exception e) {
            throw new GuiguException(201, "服务内部处理数据失败");
        }

    }

    @Override
    @com.peng.tingshu.common.trace.AuditLog(action = "BALANCE_MINUS_PROCESS", resourceType = "order", resourceId = "#p0")
    public void listenUserAccountMinus(String orderNo) {

        // 修改 lock_amount(-) 以及 total_amount(-)

        // 1. 从Redis获取锁定的对象
        String dataKey = "user:account:amount:" + orderNo;
        String lockKey = "user:account:amount:lock:" + orderNo;

        String data = redisTemplate.opsForValue().get(dataKey);
        if (StringUtils.isEmpty(data)) {
            return;
        }

        AccountLockResultVo accountLockResultVo = JSONObject.parseObject(data, AccountLockResultVo.class);
        Long userId = accountLockResultVo.getUserId();
        BigDecimal amount = accountLockResultVo.getAmount();
        String content = accountLockResultVo.getContent();
        // 2. 将锁定的金额从用户账户中减去
        Boolean aBoolean = redisTemplate.opsForValue().setIfAbsent(lockKey, "1");
        if (aBoolean) {
            try {
                int count = userAccountMapper.minus(userId, amount);
                // 3.解锁记录存放到流水表中
                userAccountService.log(userId, amount, "消费：" + content, orderNo, "1204");
                // 4.删除缓存中的锁定对象
                redisTemplate.delete(dataKey);
            } catch (Exception e) {
                throw new GuiguException(201, "消费失败");
            } finally {
                redisTemplate.delete(lockKey);
            }
        }

    }

    @Override
    @com.peng.tingshu.common.trace.AuditLog(action = "BALANCE_UNLOCK_PROCESS", resourceType = "order", resourceId = "#p0")
    public void listenUserAccountUnlock(String orderNo) {
        //  修改 lock_amount(-) 以及avaliaabl_amount(+)

        // 1、从Redis获取锁定的对象
        String dataKey = "user:account:amount:" + orderNo;
        String lockKey = "user:account:amount:lock:retry" + orderNo;
        String lockAmountResultStr = redisTemplate.opsForValue().get(dataKey);

        if (StringUtils.isEmpty(lockAmountResultStr)) {   // redis的标识
            return;
        }

        AccountLockResultVo accountLockResultVo = JSONObject.parseObject(lockAmountResultStr, AccountLockResultVo.class);
        Long userId = accountLockResultVo.getUserId();
        BigDecimal amount = accountLockResultVo.getAmount();
        String content = accountLockResultVo.getContent();
        Boolean aBoolean = redisTemplate.opsForValue().setIfAbsent(lockKey, "1");
        if (aBoolean) {
            // 2.解锁
            try {
                int count = userAccountMapper.unLock(userId, amount);
                // 3.解锁记录存放到流水表中
                userAccountService.log(userId, amount, "解锁：" + content, orderNo, "1203");
                redisTemplate.delete(dataKey);// 正常干完活才能删除缓存标识key
            } catch (Exception e) {
                throw new GuiguException(201, "解锁失败");
            } finally {
                // 4.删除缓存中的锁定对象
                redisTemplate.delete(lockKey);// 不管正常还是异常都要把锁key给删除掉
            }
        }
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    @com.peng.tingshu.common.trace.AuditLog(action = "BALANCE_RECHARGE_PROCESS", resourceType = "recharge", resourceId = "#p1")
    public void userAccountOpsRecharge(long userId, String orderNo) {
        // 1.根据订单编号以及用户id查询零钱对象
        RechargeInfo rechargeInfo = rechargeInfoMapper.selectOne(new LambdaQueryWrapper<RechargeInfo>().eq(RechargeInfo::getUserId, userId).eq(RechargeInfo::getOrderNo, orderNo));
        Assert.isNull(rechargeInfo, "订单不存在");

        // 2.修改零钱订单的状态
        int count = rechargeInfoMapper.updateRechargeStatus(userId, orderNo);
        log.info("修改零钱订单状态：{}", count > 0 ? "success" : "fail");

        // 3.修改用户账户的余额信息
        int count1 = userAccountMapper.updateUserAccount(userId, rechargeInfo.getRechargeAmount());
        log.info("修用户账户信息：{}", count1 > 0 ? "success" : "fail");

        // 4.记录用户账户流水
        userAccountService.log(userId, rechargeInfo.getRechargeAmount(), "充值:" + rechargeInfo.getRechargeAmount(), orderNo, "1201");

    }
}
