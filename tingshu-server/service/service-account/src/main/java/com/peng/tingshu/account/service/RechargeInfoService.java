package com.peng.tingshu.account.service;

import com.peng.tingshu.model.account.RechargeInfo;
import com.baomidou.mybatisplus.extension.service.IService;
import com.peng.tingshu.vo.account.RechargeInfoVo;

import java.util.Map;

public interface RechargeInfoService extends IService<RechargeInfo> {

    Map<String, Object> submitRecharge(RechargeInfoVo rechargeInfoVo);
}
