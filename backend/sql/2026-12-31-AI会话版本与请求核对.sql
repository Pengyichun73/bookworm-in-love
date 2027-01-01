-- 在暂停旧版 AI 写入后执行一次。保留原消息、反馈及运营处理记录。
USE tingshu_ai;

ALTER TABLE ai_chat_session
    ADD COLUMN parent_session_id varchar(100) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ADD COLUMN parent_trace_id char(32) CHARACTER SET ascii COLLATE ascii_bin NULL;

CREATE TABLE ai_chat_attempt (
    user_id bigint NOT NULL,
    session_id varchar(100) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    trace_id char(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    request_id varchar(100) CHARACTER SET ascii COLLATE ascii_bin NULL,
    question_id char(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    turn_no bigint NOT NULL,
    answer_key char(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    adopted tinyint NOT NULL DEFAULT 0,
    snapshot_json json NULL,
    status varchar(20) NOT NULL,
    question_time timestamp(3) NOT NULL,
    accepted_at timestamp(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (user_id, session_id, trace_id),
    UNIQUE KEY uk_user_request (user_id, request_id),
    KEY ix_turn (user_id, session_id, turn_no, adopted),
    KEY ix_question (user_id, session_id, question_id),
    KEY ix_status (user_id, session_id, status, accepted_at),
    KEY ix_trace (user_id, trace_id),
    KEY ix_retention (question_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 历史追溯号只标识当时的一组问答，不能从相同问题文字推断重试关系或原始条件。
INSERT INTO ai_chat_attempt
    (user_id,session_id,trace_id,question_id,turn_no,answer_key,adopted,status,question_time,accepted_at)
SELECT a.user_id,a.session_id,a.trace_id,a.trace_id,a.id,REPLACE(UUID(),'-',''),
       a.status='completed' AND u.status='completed' AND COALESCE(a.query_status,'') NOT IN ('unavailable','generation_failed'),
       CASE WHEN a.status='completed' AND (u.status<>'completed' OR a.query_status IN ('unavailable','generation_failed'))
            THEN 'failed' ELSE a.status END,u.create_time,a.create_time
FROM ai_chat_message a JOIN ai_chat_message u
    ON u.user_id=a.user_id AND u.session_id=a.session_id AND u.trace_id=a.trace_id AND u.role='user'
WHERE a.role='assistant';

ALTER TABLE ai_feedback
    ADD COLUMN answer_key char(32) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ADD UNIQUE KEY uk_user_answer (user_id, answer_key);

-- 仅把能唯一定位的旧反馈绑定到版本。重复提交保留原运营记录，以最后一次为准。
UPDATE ai_feedback f
JOIN (SELECT user_id,trace_id,MAX(id) AS last_id FROM ai_feedback
      WHERE user_id IS NOT NULL GROUP BY user_id,trace_id) last_vote ON last_vote.last_id=f.id
JOIN (SELECT user_id,trace_id,MAX(answer_key) AS answer_key FROM ai_chat_attempt
      WHERE status='completed' GROUP BY user_id,trace_id HAVING COUNT(*)=1) a
    ON a.user_id=f.user_id AND a.trace_id=CONVERT(f.trace_id USING ascii) COLLATE ascii_bin
SET f.answer_key=a.answer_key;
