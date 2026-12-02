package com.peng.tingshu.account.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.model.account.RechargeInfo;
import com.peng.tingshu.model.account.UserAccount;
import com.baomidou.mybatisplus.extension.service.IService;
import com.peng.tingshu.model.account.UserAccountDetail;
import com.peng.tingshu.vo.account.AccountLockResultVo;
import com.peng.tingshu.vo.account.AccountLockVo;

import java.math.BigDecimal;

public interface UserAccountService extends IService<UserAccount> {


    BigDecimal getAvailableAmount(Long userId);

    Result<AccountLockResultVo> checkAndLockAmount(AccountLockVo accountLockVo);

    RechargeInfo getRechargeInfoByOrderNo(String orderNo, Long userId);

    void log(Long userId, BigDecimal amount, String content, String orderNo, String tradeType);

    IPage<UserAccountDetail> findUserConsumePage(IPage<UserAccountDetail> page, Long userId);

    IPage<UserAccountDetail> findUserRechargePage(IPage<UserAccountDetail> page, Long userId);
}
