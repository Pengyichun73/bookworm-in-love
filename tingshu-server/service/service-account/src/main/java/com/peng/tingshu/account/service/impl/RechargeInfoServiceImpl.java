package com.peng.tingshu.account.service.impl;

import com.peng.tingshu.account.mapper.RechargeInfoMapper;
import com.peng.tingshu.account.service.RechargeInfoService;
import com.peng.tingshu.common.constant.SystemConstant;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.model.account.RechargeInfo;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.peng.tingshu.vo.account.RechargeInfoVo;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.RandomStringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;

@Service
@SuppressWarnings({"unchecked", "rawtypes"})
@Slf4j
public class RechargeInfoServiceImpl extends ServiceImpl<RechargeInfoMapper, RechargeInfo> implements RechargeInfoService {

	@Autowired
	private RechargeInfoMapper rechargeInfoMapper;


	@Override
	public Map<String, Object> submitRecharge(RechargeInfoVo rechargeInfoVo) {

		RechargeInfo rechargeInfo = new RechargeInfo();
		rechargeInfo.setUserId(AuthContextHolder.getUserId());
		String orderNo = RandomStringUtils.random(15,false,true);
		rechargeInfo.setOrderNo(orderNo);
		rechargeInfo.setRechargeStatus(SystemConstant.ORDER_STATUS_UNPAID);
		rechargeInfo.setRechargeAmount(rechargeInfoVo.getAmount());
		rechargeInfo.setPayWay(rechargeInfoVo.getPayWay());
		int insert = rechargeInfoMapper.insert(rechargeInfo);
		log.info("保存零钱订单状态:{}", insert);
		Map<String, Object> map = new HashMap<>();
		map.put("orderNo", orderNo);
		return map;
	}
}
