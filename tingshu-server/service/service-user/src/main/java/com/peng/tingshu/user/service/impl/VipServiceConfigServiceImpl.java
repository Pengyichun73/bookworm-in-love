package com.peng.tingshu.user.service.impl;

import com.peng.tingshu.model.user.VipServiceConfig;
import com.peng.tingshu.user.mapper.VipServiceConfigMapper;
import com.peng.tingshu.user.service.VipServiceConfigService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@SuppressWarnings({"unchecked", "rawtypes"})
public class VipServiceConfigServiceImpl extends ServiceImpl<VipServiceConfigMapper, VipServiceConfig> implements VipServiceConfigService {

	@Autowired
	private VipServiceConfigMapper vipServiceConfigMapper;

	@Override
	public List<VipServiceConfig> findAll() {
		return vipServiceConfigMapper.selectList(null);
	}
}
