package com.peng.tingshu.ai.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.util.Date;

@Data
@TableName("ai_eval_run")
public class AiEvalRun {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String datasetVersion;
    private Integer caseCount;
    private BigDecimal answerAccuracy;
    private BigDecimal citationHitRate;
    private BigDecimal hallucinationRate;
    private BigDecimal toolSuccessRate;
    private BigDecimal refusalCorrectness;
    private Long p50LatencyMs;
    private Long p95LatencyMs;
    private BigDecimal avgTokens;
    private Date createTime;
}
