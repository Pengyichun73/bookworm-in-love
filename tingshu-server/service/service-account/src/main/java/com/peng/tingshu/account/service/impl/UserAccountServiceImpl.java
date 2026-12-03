package com.peng.tingshu.account.service.impl;

import com.alibaba.fastjson.JSONObject;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.peng.tingshu.account.mapper.RechargeInfoMapper;
import com.peng.tingshu.account.mapper.UserAccountDetailMapper;
import com.peng.tingshu.account.mapper.UserAccountMapper;
import com.peng.tingshu.account.service.UserAccountService;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.result.ResultCodeEnum;
import com.peng.tingshu.model.account.RechargeInfo;
import com.peng.tingshu.model.account.UserAccount;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.peng.tingshu.model.account.UserAccountDetail;
import com.peng.tingshu.vo.account.AccountLockResultVo;
import com.peng.tingshu.vo.account.AccountLockVo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.List;

@Slf4j
@Service
@SuppressWarnings({"unchecked", "rawtypes"})
public class UserAccountServiceImpl extends ServiceImpl<UserAccountMapper, UserAccount> implements UserAccountService {

	@Autowired
	private UserAccountMapper userAccountMapper;
	@Autowired
	private UserAccountDetailMapper userAccountDetailMapper;
    @Autowired
    private StringRedisTemplate redisTemplate;
	@Autowired
	private RechargeInfoMapper rechargeInfoMapper;
	@Autowired
	private com.peng.tingshu.common.trace.AuditLogWriter auditLogWriter;

	@Override
	public BigDecimal getAvailableAmount(Long userId) {
		LambdaQueryWrapper<UserAccount> wrapper = new LambdaQueryWrapper<>();
		wrapper.eq(UserAccount::getUserId, userId);
		UserAccount userAccount = userAccountMapper.selectOne(wrapper);
		if (userAccount == null) {
			throw new GuiguException(503, "账户尚未初始化，请稍后重试");
		}
		return userAccount.getAvailableAmount();
	}

	// 场景：本质 1号用户 锁50元     数据库 1:50
	// SQL1：检查余额
	// select  aviliable_amount  from user_amount where  user_id= #{userId} and aviliable_amount> #{amount}
	// SQL2: 锁定余额
	// update  user_account set  lock_amount=lock_amount+amount, aviliable_amount=aviliable_amount-#{amount} where user_id= #{userId}
	// 一条：CAS思想的SQL层面落地（）
	//   update  user_account set  lock_amount=lock_amount+amount, aviliable_amount=aviliable_amount-#{amount} where user_id= #{userId} and aviliable_amount>= #{amount}

	//  多个人修改：---修改之前先来问一下 当前这个资源是不是符合我预期的 如果是 则修改 如果不是别修改（或者告诉你修改失败）
	// CAS(比较并交换) compare And Swap
	// 1.查询余额是否充足
	// 伪SQL
	// select  aviliable_amount  from user_amount where  user_id= #{userId} and aviliable_amount> #{amount}
	// 2.1 如果余额不充足 余额不充足 抛出非200的状态码
	// 2.2 如果余额充足 锁定余额
	// 伪SQL
	// update  user_account set  lock_amount=lock_amount+amount, aviliable_amount=aviliable_amount-#{amount} where user_id= #{userId}

	//  未来OpenFeign可能会多次调用
	// 使用OpenFeign的时候一定要注意幂等性保证
	// OpenFeign有重试机制。默认没有使用，但是程序员可以手动打开重试机制  // 底层提供的重试器会重试5次。每次重试间隔会不一样。

	// openFeign在第一次调用的时候 出现了网络抖动（1min）
	// 开启了重试，30s OpenFeign进行第一次重试调用

	// OpenFeign第一次重试时间30s
	// OpenFeign第二次重试时间50s
	// OpenFeign第三次重试时间1min
	// OpenFeign第四次重试时间2min
	// OpenFeign第五次重试时间3min

	// 场景：1号用户 可用余额100块钱
	// 第一次调用1号用户余额充足，扣减50 剩下50   ---
	// 第二次OpenFeign重试继续调用1号用户余额还是充足，又扣减50 剩下0   ---
	// 不满足幂等性

	// 解决：
	// 如果第一个人干期间 第二人不能做（加分布式）
	// 如果第一个人干完了 也不能做（利用缓存的标识）
	@Override
	@Transactional(rollbackFor = Exception.class)
	@com.peng.tingshu.common.trace.AuditLog(action = "BALANCE_LOCK_PROCESS", resourceType = "order", resourceId = "#p0.orderNo", actorId = "#p0.userId", amount = "#p0.amount")
	public Result<AccountLockResultVo> checkAndLockAmount(AccountLockVo accountLockVo) {
		// 1.获取变量
		Long userId = accountLockVo.getUserId();
		BigDecimal amount = accountLockVo.getAmount();
		String content = accountLockVo.getContent();
		String orderNo = accountLockVo.getOrderNo();
		// 分布式锁key + 流水数据key ： 分布式锁防止第二个人进行锁定，流水数据key是保证第一个人做完了，第二个人也不能做
		String dataKey = "user:account:amount:" + orderNo;
		String lockKey = "user:account:amount:lock:" + orderNo;

		// 2.添加分布式锁
		Boolean aBoolean = redisTemplate.opsForValue().setIfAbsent(lockKey, "1");
		if(!aBoolean){
			return Result.build(null, ResultCodeEnum.ACCOUNT_LOCK_REPEAT); //重复锁定，第一个人还没处理完
		}

		// 3.判断余额是否充足和修改余额作为原子操作利用CAS思想（比较并交换）
        try {
            String result = redisTemplate.opsForValue().get(dataKey);
            if(!StringUtils.isEmpty(result)){
                return Result.build(JSONObject.parseObject(result, AccountLockResultVo.class), ResultCodeEnum.ACCOUNT_LOCK_REPEAT);
            }
            int count = userAccountMapper.checkAndLockAmount(userId, amount, orderNo);
            // 3.1 如果锁定失败（可用金额小于锁定金额）
            if(count == 0) return Result.build(null, ResultCodeEnum.ACCOUNT_LOCK_ERROR);
            // 3.2 锁定成功 构建AccountLockResultVo
            AccountLockResultVo accountLockResultVo = new AccountLockResultVo();
            accountLockResultVo.setUserId(userId);
            accountLockResultVo.setAmount(amount);
            accountLockResultVo.setContent(content);

            // 3.3 记录流水到数据库中（这是一个自己定义的方法）
            this.log(userId, amount, "锁定：" + content, orderNo, "1202");

            // 3.4 保存到redis中（主要是为了解锁和消费的时候取数据方便）
            redisTemplate.opsForValue().set(dataKey, JSONObject.toJSONString(accountLockResultVo));

            // 3.5 返回锁定对象
            return Result.ok(accountLockResultVo);
        } catch (Exception e) {
			// OpenFeign业务执行期间出现了异常 让openFeign进行重试(TODO)
			throw new GuiguException(400, "服务内部处理数据出现了异常");
        } finally {
			// 3.5 释放锁(一定写在finally)
			redisTemplate.delete(lockKey);
        }
    }

	@Override
	public RechargeInfo getRechargeInfoByOrderNo(String orderNo, Long userId) {

		LambdaQueryWrapper<RechargeInfo> wrapper = new LambdaQueryWrapper<>();
		wrapper.eq(RechargeInfo::getOrderNo, orderNo);
		wrapper.eq(RechargeInfo::getUserId, userId);
		return rechargeInfoMapper.selectOne(wrapper);
	}

	@Override
	public void log(Long userId, BigDecimal amount, String content, String orderNo, String tradeType) {

		UserAccountDetail userAccountDetail = new UserAccountDetail();
		userAccountDetail.setUserId(userId);
		userAccountDetail.setTitle(content);
		userAccountDetail.setTradeType(tradeType);
		userAccountDetail.setAmount(amount);
		userAccountDetail.setOrderNo(orderNo);
		java.util.Map<String, String> auditFields = java.util.Map.of("action", "BALANCE_LEDGER_WRITE", "resourceType", "order",
				"resourceId", orderNo == null ? "" : orderNo,
				"userId", userId == null ? "" : userId.toString(),
				"amount", amount == null ? "" : amount.toPlainString());
		try {
			userAccountDetailMapper.insert(userAccountDetail);
		} catch (RuntimeException failure) {
			auditLogWriter.record(auditFields, "FAILED", failure.getClass().getSimpleName());
			throw failure;
		}
		auditLogWriter.record(auditFields, "RETURNED", "ledger_insert_returned_not_proof_of_business_commit");
	}

	@Override
	public IPage<UserAccountDetail> findUserConsumePage(IPage<UserAccountDetail> page, Long userId) {
		LambdaQueryWrapper<UserAccountDetail> wrapper = new LambdaQueryWrapper<>();
		wrapper.eq(UserAccountDetail::getUserId, userId);
		wrapper.eq(UserAccountDetail::getTradeType, "1204");
		wrapper.eq(UserAccountDetail::getIsDeleted, 0);
		wrapper.orderByDesc(UserAccountDetail::getUpdateTime);
		return userAccountDetailMapper.selectPage(page, wrapper);
	}

	@Override
	public IPage<UserAccountDetail> findUserRechargePage(IPage<UserAccountDetail> page, Long userId) {
		LambdaQueryWrapper<UserAccountDetail> wrapper = new LambdaQueryWrapper<>();
		wrapper.eq(UserAccountDetail::getUserId, userId);
		wrapper.eq(UserAccountDetail::getTradeType, "1201");
		wrapper.eq(UserAccountDetail::getIsDeleted, 0);
		wrapper.orderByDesc(UserAccountDetail::getUpdateTime);
		return userAccountDetailMapper.selectPage(page, wrapper);
	}
}
