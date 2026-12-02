package com.peng.tingshu.order.mapper;

import com.peng.tingshu.model.order.OrderInfo;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface OrderInfoMapper extends BaseMapper<OrderInfo> {

    List<Long> getItemTypeTrackIsPadding(@Param("userId")Long userId, @Param("itemType") @NotEmpty(message = "付款项目类型不能为空") String itemType);

    Long getItemTypeAlbumAndVipIsPadding(@Param("userId")Long userId, @Param("itemType")@NotEmpty(message = "付款项目类型不能为空") String itemType, @Param("itemId")@Positive(message = "付款项目类型Id不能为空") Long itemId);

    int cancelOrder(String orderNo);

    int updateOrderStatus(@Param("userId")Long userId, @Param("orderNo") String orderNo);
}
