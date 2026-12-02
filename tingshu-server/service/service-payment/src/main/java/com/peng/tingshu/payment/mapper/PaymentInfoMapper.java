package com.peng.tingshu.payment.mapper;

import com.peng.tingshu.model.payment.PaymentInfo;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface PaymentInfoMapper extends BaseMapper<PaymentInfo> {

    @Update("update payment_info set payment_status = '1402' \n" +
            "WHERE payment_status = '1401' and order_no = #{orderNo}")
    int updatePaymentInfoStatus(@Param("orderNo")String orderNo);
}
