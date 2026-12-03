package com.peng.tingshu.user.strategy.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.model.user.UserInfo;
import com.peng.tingshu.model.user.UserVipService;
import com.peng.tingshu.model.user.VipServiceConfig;
import com.peng.tingshu.user.mapper.UserInfoMapper;
import com.peng.tingshu.user.mapper.UserVipServiceMapper;
import com.peng.tingshu.user.mapper.VipServiceConfigMapper;
import com.peng.tingshu.user.strategy.ProcessPaidRecord;
import com.peng.tingshu.vo.user.UserPaidRecordVo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Calendar;
import java.util.Date;
import java.util.List;

/**
 * @author love_ovo
 * @ClassName VipTypePaidRecord.java
 * @createTime 2025年08月03日 22:14:00
 */
@Service(value="1003")
@Slf4j
public class VipTypePaidRecord implements ProcessPaidRecord {

    @Autowired
    private UserInfoMapper userInfoMapper;
    @Autowired
    private VipServiceConfigMapper vipServiceConfigMapper;
    @Autowired
    private UserVipServiceMapper userVipServiceMapper;

    @Override
    public void processDiffItemTypePaidRecord(UserPaidRecordVo userPaidRecordVo) {

        String orderNo = userPaidRecordVo.getOrderNo();
        Long userId = userPaidRecordVo.getUserId();
        List<Long> itemIdList = userPaidRecordVo.getItemIdList();

        // 1.幂等性校验（检查该订单是否已经在流水表中，如果在不用保存，反之保存）
        LambdaQueryWrapper<UserVipService> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(UserVipService::getOrderNo, orderNo);
        wrapper.eq(UserVipService::getUserId, userId);
        UserVipService userVipService = userVipServiceMapper.selectOne(wrapper);
        if(userVipService != null) {
            log.error("订单{}用户{}已经存在", orderNo, userId);
            return;
        }

        // 2.封装流水信息
        userVipService = new UserVipService();
        userVipService.setOrderNo(orderNo);
        userVipService.setUserId(userId);
        userVipService.setStartTime(new Date());

        // 3.处理vip到期日期
        // 3.1 查询vip套餐信息
        VipServiceConfig vipServiceConfig = vipServiceConfigMapper.selectById(itemIdList.get(0));
        if(vipServiceConfig == null) {
            throw new GuiguException(201, "该套餐信息不存在");
        }

        Integer serviceMonth = vipServiceConfig.getServiceMonth();

        // 3.2 查询用户信息
        UserInfo userInfo = userInfoMapper.selectById(userId);
        if(userInfo == null) {
            throw new GuiguException(201, "该用户信息不存在");
        }

        // 3.3处理用户身份，得到用户之前的vip到期时间
        Integer isVip = userInfo.getIsVip();
        Date vipExpireTime = userInfo.getVipExpireTime();// 获取vip过期时间

        Calendar instance = Calendar.getInstance();  // 得到日历对象

        // 3.4 不是vip
        if ((isVip + "").equals("0")) {
            instance.setTime(new Date());
        } else {
            // 是vip(过期了)
            if (vipExpireTime == null || vipExpireTime.before(new Date())) {
                instance.setTime(new Date());
            } else {
                // 是vip(没过期)
                instance.setTime(vipExpireTime);
            }
        }

        instance.add(Calendar.MONTH, serviceMonth);  //用当前时间+套餐时间
        userVipService.setExpireTime(instance.getTime());  // vip过期时间【当前时间+套餐时间】

        // 4. 记录流水
        int insert = userVipServiceMapper.insert(userVipService);
        log.info("记录vip套餐流水：{}", insert > 0 ? "success" : "error");

        // 5. 修改用户信息
        userInfo.setIsVip(1);
        userInfo.setVipExpireTime(instance.getTime());
        int i = userInfoMapper.updateById(userInfo);
        log.info("修改用户信息：{}", i > 0 ? "success" : "error");
    }
}
