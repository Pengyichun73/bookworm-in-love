package com.peng.tingshu.live.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("live_follow")
public class LiveFollow {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private Long hostId;
    private Date createTime;
}
