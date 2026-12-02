package com.peng.tingshu.account.api;

import com.peng.tingshu.account.service.RechargeInfoService;
import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.vo.account.RechargeInfoVo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@Tag(name = "充值管理")
@RestController
@RequestMapping("api/account/rechargeInfo")
@SuppressWarnings({"unchecked", "rawtypes"})
public class RechargeInfoApiController {

	@Autowired
	private RechargeInfoService rechargeInfoService;

//	Request URL: http://localhost:8500/api/account/rechargeInfo/submitRecharge
	@PostMapping("submitRecharge")
	@TingshuLogin
	@Operation(summary = "零钱充值")
	@com.peng.tingshu.common.trace.AuditLog(action = "RECHARGE_SUBMIT", resourceType = "recharge", resourceId = "#result.data['orderNo']")
	public Result submitRecharge(@RequestBody RechargeInfoVo rechargeInfoVo) {

		Map<String, Object> map = rechargeInfoService.submitRecharge(rechargeInfoVo);
		return Result.ok(map);
	}
}

