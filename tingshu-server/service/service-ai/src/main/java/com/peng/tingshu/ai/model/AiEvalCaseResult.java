package com.peng.tingshu.ai.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("ai_eval_case_result")
public class AiEvalCaseResult {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long runId;
    private String caseId;
    private String question;
    private String expectedPoints;
    private String answer;
    private Boolean citationHit;
    private Boolean hallucination;
    private Boolean toolSuccess;
    private Boolean refusalCorrect;
    private Long latencyMs;
}
