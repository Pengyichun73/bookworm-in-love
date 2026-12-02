package com.peng.tingshu.ai.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("ai_kb_document")
public class KbDocument {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String title;
    private String category;
    private String sourceType;
    private String status;
    private String version;
    private String content;
    private Date createTime;
    private Date updateTime;
    private Integer isDeleted;
}
