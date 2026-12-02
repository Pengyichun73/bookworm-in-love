package com.peng.tingshu.vo.order;

import com.peng.tingshu.model.order.OrderInfo;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class OrderPageVo {
    private List<OrderInfo> records = new ArrayList<>();
    private long total;
    private long current;
    private long size;
}
