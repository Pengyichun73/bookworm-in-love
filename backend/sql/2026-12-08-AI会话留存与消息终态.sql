USE `tingshu_ai`;

CREATE TABLE IF NOT EXISTS `ai_chat_session` (
    `id` bigint NOT NULL AUTO_INCREMENT,
    `user_id` bigint NOT NULL,
    `session_id` varchar(100) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    `title` varchar(200) NOT NULL,
    `message_count` bigint NOT NULL DEFAULT 0,
    `last_status` varchar(20) NOT NULL DEFAULT 'completed',
    `create_time` timestamp(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `update_time` timestamp(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `is_deleted` tinyint NOT NULL DEFAULT 0,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_session` (`user_id`, `session_id`),
    KEY `idx_user_recent` (`user_id`, `is_deleted`, `update_time`),
    KEY `idx_session_expiry` (`is_deleted`, `update_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS `ai_chat_message` (
    `id` bigint NOT NULL AUTO_INCREMENT,
    `user_id` bigint NOT NULL,
    `session_id` varchar(100) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    `trace_id` char(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    `role` varchar(10) NOT NULL,
    `content` mediumtext NOT NULL,
    `status` varchar(20) NOT NULL,
    `query_status` varchar(40) DEFAULT NULL,
    `retrieval_mode` varchar(40) DEFAULT NULL,
    `payload_json` json DEFAULT NULL,
    `create_time` timestamp(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_session_trace_role` (`user_id`, `session_id`, `trace_id`, `role`),
    KEY `idx_session_messages` (`user_id`, `session_id`, `id`),
    KEY `idx_session_completed` (`user_id`, `session_id`, `role`, `status`, `id`),
    KEY `idx_message_expiry` (`create_time`),
    CONSTRAINT `chk_chat_role` CHECK (`role` IN ('user', 'assistant')),
    CONSTRAINT `chk_chat_status` CHECK (`status` IN ('completed', 'cancelled', 'failed'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
