package com.peng.tingshu.ai.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("ai_feedback")
public class AiFeedback {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String traceId;
    private String question;
    private String answerDigest;
    private Integer helpful;
    private String reason;
    private Date createTime;
}
