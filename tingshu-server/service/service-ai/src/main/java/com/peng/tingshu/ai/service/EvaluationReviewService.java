package com.peng.tingshu.ai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.peng.tingshu.common.execption.GuiguException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class EvaluationReviewService {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    public EvaluationReviewService(JdbcTemplate jdbc, ObjectMapper json) { this.jdbc = jdbc; this.json = json; }
    public record Review(String caseId, Boolean answerCorrect, Boolean citationCorrect, Boolean refusalCorrect, Boolean toolCorrect,
                         int unsupportedClaims, int totalClaims, Set<String> goldUnits, List<String> rankedUnits, int k, String note) { }

    @Transactional
    public void review(long runId, Review review) throws com.fasterxml.jackson.core.JsonProcessingException {
        if (review.caseId() == null || review.note() == null || review.note().isBlank() || review.note().length() > 1000
                || review.totalClaims() < 0 || review.unsupportedClaims() < 0 || review.unsupportedClaims() > review.totalClaims()
                || review.goldUnits() == null || review.goldUnits().size() > 100 || review.rankedUnits() == null || review.rankedUnits().size() > 100
                || review.goldUnits().stream().anyMatch(value -> value == null || value.length() > 300)
                || review.rankedUnits().stream().anyMatch(value -> value == null || value.length() > 300)) throw new GuiguException(400, "人工评价字段无效");
        if (jdbc.queryForList("SELECT id FROM ai_eval_case_result WHERE run_id=? AND case_id=?", runId, review.caseId()).size() != 1) throw new GuiguException(404, "评价题目不存在或不唯一");
        var retrieval = EvaluationQuality.retrieval(review.goldUnits(), review.rankedUnits(), review.k());
        jdbc.update("INSERT INTO ai_eval_review(run_id,case_id,answer_correct,citation_correct,refusal_correct,tool_correct,unsupported_claims,total_claims,recall_at_k,precision_at_k,mrr_at_k,evidence_json,note) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?) "
                + "ON DUPLICATE KEY UPDATE answer_correct=VALUES(answer_correct),citation_correct=VALUES(citation_correct),refusal_correct=VALUES(refusal_correct),tool_correct=VALUES(tool_correct),unsupported_claims=VALUES(unsupported_claims),total_claims=VALUES(total_claims),recall_at_k=VALUES(recall_at_k),precision_at_k=VALUES(precision_at_k),mrr_at_k=VALUES(mrr_at_k),evidence_json=VALUES(evidence_json),note=VALUES(note)",
                runId, review.caseId(), review.answerCorrect(), review.citationCorrect(), review.refusalCorrect(), review.toolCorrect(), review.unsupportedClaims(), review.totalClaims(),
                retrieval.recall(), retrieval.precision(), retrieval.mrr(), json.writeValueAsString(Map.of("goldUnits", review.goldUnits(), "rankedUnits", review.rankedUnits(), "k", review.k())), review.note());
    }

    public Map<String, Object> report(long runId) {
        var rows = jdbc.queryForList("SELECT * FROM ai_eval_run WHERE id=?", runId);
        if (rows.isEmpty()) throw new GuiguException(404, "评价批次不存在");
        return Map.of("run", rows.get(0), "reviewed", jdbc.queryForMap("SELECT COUNT(*) AS reviewedCases,COUNT(answer_correct) AS answerCases,AVG(answer_correct) AS answerAccuracy,COUNT(citation_correct) AS citationCases,AVG(citation_correct) AS citationCorrectness,COUNT(refusal_correct) AS refusalCases,AVG(refusal_correct) AS refusalCorrectness,COUNT(tool_correct) AS toolCases,AVG(tool_correct) AS toolCorrectness,AVG(recall_at_k) AS recallAtK,AVG(precision_at_k) AS precisionAtK,AVG(mrr_at_k) AS mrrAtK,SUM(unsupported_claims)/NULLIF(SUM(total_claims),0) AS unsupportedClaimRate FROM ai_eval_review WHERE run_id=?", runId),
                "cases", jdbc.queryForList("SELECT c.case_id,c.question,c.answer,c.citation_hit,c.latency_ms,r.note,r.answer_correct,r.citation_correct,r.refusal_correct,r.tool_correct FROM ai_eval_case_result c LEFT JOIN ai_eval_review r ON r.run_id=c.run_id AND r.case_id=c.case_id WHERE c.run_id=? ORDER BY c.id LIMIT 100", runId),
                "note", "旧citation_hit_rate仅代表引用覆盖；质量均值仅覆盖人工填写的非空判定，必须同时查看分母。无人工审核不产生准确率。不同K或证据版本请分批，不直接比较。");
    }
}
