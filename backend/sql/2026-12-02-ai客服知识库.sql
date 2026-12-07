-- 恋上听书：AI 客服知识库与评估表
-- 依据：backend 计划中的 service-ai 设计；执行前请备份。

CREATE DATABASE IF NOT EXISTS `tingshu_ai`
    DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

USE `tingshu_ai`;

CREATE TABLE IF NOT EXISTS `ai_kb_document` (
    `id` bigint NOT NULL AUTO_INCREMENT,
    `title` varchar(200) NOT NULL,
    `category` varchar(50) DEFAULT NULL,
    `source_type` varchar(20) NOT NULL DEFAULT 'faq',
    `status` varchar(20) NOT NULL DEFAULT 'active',
    `version` varchar(20) NOT NULL DEFAULT '1',
    `content` mediumtext,
    `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    `is_deleted` tinyint NOT NULL DEFAULT 0,
    PRIMARY KEY (`id`),
    KEY `idx_status` (`status`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = 'AI 知识库文档';

CREATE TABLE IF NOT EXISTS `ai_kb_chunk` (
    `id` bigint NOT NULL AUTO_INCREMENT,
    `document_id` bigint NOT NULL,
    `chunk_no` int NOT NULL,
    `content` text NOT NULL,
    `token_count` int DEFAULT NULL,
    `embedding_status` varchar(20) NOT NULL DEFAULT 'pending',
    `qdrant_point_id` varchar(64) DEFAULT NULL,
    `content_hash` char(32) DEFAULT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uniq_document_chunk` (`document_id`, `chunk_no`),
    KEY `idx_embedding_status` (`embedding_status`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = 'AI 知识库切片';

CREATE TABLE IF NOT EXISTS `ai_eval_run` (
    `id` bigint NOT NULL AUTO_INCREMENT,
    `dataset_version` varchar(50) NOT NULL,
    `case_count` int NOT NULL DEFAULT 0,
    `answer_accuracy` decimal(6,4) DEFAULT NULL,
    `citation_hit_rate` decimal(6,4) DEFAULT NULL,
    `hallucination_rate` decimal(6,4) DEFAULT NULL,
    `tool_success_rate` decimal(6,4) DEFAULT NULL,
    `refusal_correctness` decimal(6,4) DEFAULT NULL,
    `p50_latency_ms` bigint DEFAULT NULL,
    `p95_latency_ms` bigint DEFAULT NULL,
    `avg_tokens` decimal(10,2) DEFAULT NULL,
    `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = 'AI 客服评估批次';

CREATE TABLE IF NOT EXISTS `ai_eval_case_result` (
    `id` bigint NOT NULL AUTO_INCREMENT,
    `run_id` bigint NOT NULL,
    `case_id` varchar(64) NOT NULL,
    `question` varchar(500) DEFAULT NULL,
    `expected_points` varchar(500) DEFAULT NULL,
    `answer` text,
    `citation_hit` tinyint DEFAULT NULL,
    `hallucination` tinyint DEFAULT NULL,
    `tool_success` tinyint DEFAULT NULL,
    `refusal_correct` tinyint DEFAULT NULL,
    `latency_ms` bigint DEFAULT NULL,
    PRIMARY KEY (`id`),
    KEY `idx_run_id` (`run_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = 'AI 客服评估逐条结果';

CREATE TABLE IF NOT EXISTS `ai_feedback` (
    `id` bigint NOT NULL AUTO_INCREMENT,
    `user_id` bigint DEFAULT NULL,
    `trace_id` varchar(64) DEFAULT NULL,
    `question` varchar(500) DEFAULT NULL,
    `answer_digest` varchar(500) DEFAULT NULL,
    `helpful` tinyint DEFAULT NULL,
    `reason` varchar(500) DEFAULT NULL,
    `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_trace_id` (`trace_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = 'AI 客服用户反馈';

-- FAQ 数据与结构分离，不再写入未经核对的支付渠道和退款承诺。
-- 完成增量同步、私有来源隔离和公开来源关联迁移后，另行审阅并执行：
-- backend/sql/2026-12-07-AI知识治理FAQ.sql
