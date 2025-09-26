package com.peng.tingshu.account.mapper;

import com.peng.tingshu.model.account.UserAccount;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;

@Mapper
public interface UserAccountMapper extends BaseMapper<UserAccount> {

    int checkAndLockAmount(@Param("userId") Long userId, @Param("amount")BigDecimal amount,@Param("orderNo") String orderNo);

    int minus(@Param("userId") Long userId, @Param("amount") BigDecimal amount);

    int unLock(@Param("userId") Long userId, @Param("amount") BigDecimal amount);

    int updateUserAccount(@Param("userId") long userId, @Param("rechargeAmount") BigDecimal rechargeAmount);
}
