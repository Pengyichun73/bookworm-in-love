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

-- 初始 FAQ（可替换为真实内容后重建索引）
INSERT INTO `ai_kb_document` (`title`, `category`, `content`)
SELECT '会员与订阅说明', 'membership',
       '## 会员权益\n会员可以免费收听标注为 VIP 免费的专辑。\n\n## 订阅与购买\n订阅是把专辑加入书架，购买是获得付费专辑的收听权限，两者不同。\n\n## 退款\n虚拟内容一经购买不支持无理由退款，若支付异常请联系人工客服。'
WHERE NOT EXISTS (SELECT 1 FROM `ai_kb_document` WHERE `title` = '会员与订阅说明');

INSERT INTO `ai_kb_document` (`title`, `category`, `content`)
SELECT '订单与支付常见问题', 'order',
       '## 支付方式\n支持微信支付与账户余额支付。\n\n## 订单状态\n未支付订单会在一段时间后自动关闭，已支付订单可在“我的订单”查看。\n\n## 支付未到账\n若扣款成功但订单未更新，请稍后刷新；仍未更新请提供订单号联系人工客服。'
WHERE NOT EXISTS (SELECT 1 FROM `ai_kb_document` WHERE `title` = '订单与支付常见问题');
