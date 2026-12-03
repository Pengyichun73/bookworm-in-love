package com.peng.tingshu.account.rpc;

import com.peng.tingshu.account.service.RechargeInfoService;
import com.peng.tingshu.account.service.UserAccountService;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.model.account.RechargeInfo;
import com.peng.tingshu.vo.account.AccountLockResultVo;
import com.peng.tingshu.vo.account.AccountLockVo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;

/**
 * @author love_ovo
 * @ClassName UserAccountRpcController.java
 * @createTime 2025年07月28日 23:32:00
 */
@RestController
@RequestMapping("/api/inner/accountinfo")
public class UserAccountRpcController {
    @Autowired
    private com.peng.tingshu.account.service.BalancePaymentService balancePayments;

    @PostMapping("/payBalance")
    public Result payBalance(@RequestBody AccountLockVo request) {
        balancePayments.pay(request);
        return Result.ok();
    }
    @Autowired
    private UserAccountService userAccountService;

    @Autowired
    private RechargeInfoService rechargeInfoService;


    @PostMapping("/checkAndLockAmount")
    Result<AccountLockResultVo> checkAndLockAmount(@RequestBody AccountLockVo accountLockVo) {

        return userAccountService.checkAndLockAmount(accountLockVo);

    }

    @PostMapping("/getRechargeInfoByOrderNo/{orderNo}/{userId}")
    Result<RechargeInfo> getRechargeInfoByOrderNo(@PathVariable(value = "orderNo") String orderNo, @PathVariable(value = "userId") Long userId) {

        RechargeInfo rechargeInfo = userAccountService.getRechargeInfoByOrderNo(orderNo, userId);
        return Result.ok(rechargeInfo);

    }
}
