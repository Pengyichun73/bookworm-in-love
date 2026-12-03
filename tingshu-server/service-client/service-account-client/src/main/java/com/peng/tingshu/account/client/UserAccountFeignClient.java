package com.peng.tingshu.account.client;

import com.peng.tingshu.account.client.impl.UserAccountDegradeFeignClient;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.model.account.RechargeInfo;
import com.peng.tingshu.vo.account.AccountLockResultVo;
import com.peng.tingshu.vo.account.AccountLockVo;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * <p>
 * 产品列表API接口
 * </p>
 *
 * @author qy
 */
@FeignClient(value = "service-account", fallback = UserAccountDegradeFeignClient.class, path = "/api/inner/accountinfo")
public interface UserAccountFeignClient {
    @PostMapping("/payBalance")
    Result payBalance(@RequestBody AccountLockVo accountLockVo);

    @PostMapping("/checkAndLockAmount")
    Result<AccountLockResultVo> checkAndLockAmount(@RequestBody AccountLockVo accountLockVo);

    @PostMapping("/getRechargeInfoByOrderNo/{orderNo}/{userId}")
    Result<RechargeInfo> getRechargeInfoByOrderNo(@PathVariable(value = "orderNo") String orderNo, @PathVariable(value = "userId") Long userId);
}
