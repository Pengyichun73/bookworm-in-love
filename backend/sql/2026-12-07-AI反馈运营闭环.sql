USE tingshu_ai;
CREATE TABLE IF NOT EXISTS ai_feedback_resolution (
  feedback_id bigint NOT NULL PRIMARY KEY,
  state varchar(30) NOT NULL,
  note varchar(1000) NOT NULL,
  faq_id bigint DEFAULT NULL,
  update_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_eval_review (
  run_id bigint NOT NULL,
  case_id varchar(64) NOT NULL,
  answer_correct tinyint DEFAULT NULL,
  citation_correct tinyint DEFAULT NULL,
  refusal_correct tinyint DEFAULT NULL,
  tool_correct tinyint DEFAULT NULL,
  unsupported_claims int NOT NULL DEFAULT 0,
  total_claims int NOT NULL DEFAULT 0,
  recall_at_k decimal(10,6) DEFAULT NULL,
  precision_at_k decimal(10,6) DEFAULT NULL,
  mrr_at_k decimal(10,6) DEFAULT NULL,
  evidence_json text NOT NULL,
  note varchar(1000) NOT NULL,
  update_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY(run_id,case_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
