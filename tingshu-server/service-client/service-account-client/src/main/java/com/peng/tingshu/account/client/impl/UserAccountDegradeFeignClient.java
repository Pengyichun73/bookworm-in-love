package com.peng.tingshu.account.client.impl;


import com.peng.tingshu.account.client.UserAccountFeignClient;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.model.account.RechargeInfo;
import com.peng.tingshu.vo.account.AccountLockResultVo;
import com.peng.tingshu.vo.account.AccountLockVo;
import org.springframework.stereotype.Component;

@Component
public class UserAccountDegradeFeignClient implements UserAccountFeignClient {
    @Override
    public Result payBalance(AccountLockVo accountLockVo) {
        return Result.fail();
    }

    @Override
    public Result<AccountLockResultVo> checkAndLockAmount(AccountLockVo accountLockVo) {
        return Result.fail();
    }

    @Override
    public Result<RechargeInfo> getRechargeInfoByOrderNo(String orderNo, Long userId) {
        return Result.fail();
    }
}
