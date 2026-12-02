-- 恋上听书：直播关注与连麦申请
-- 执行前请备份；本脚本只新增表，不修改既有业务数据。

USE `tingshu_live`;

CREATE TABLE IF NOT EXISTS `live_follow` (
    `id` bigint NOT NULL AUTO_INCREMENT COMMENT '编号',
    `user_id` bigint NOT NULL COMMENT '关注人',
    `host_id` bigint NOT NULL COMMENT '主播用户id',
    `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '关注时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uniq_user_host` (`user_id`, `host_id`),
    KEY `idx_host_id` (`host_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '直播关注关系';

CREATE TABLE IF NOT EXISTS `live_mic_request` (
    `id` bigint NOT NULL AUTO_INCREMENT COMMENT '编号',
    `room_id` bigint NOT NULL COMMENT '直播间id',
    `user_id` bigint NOT NULL COMMENT '申请人',
    `status` varchar(16) NOT NULL DEFAULT 'pending' COMMENT 'pending/approved/rejected',
    `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uniq_room_user` (`room_id`, `user_id`),
    KEY `idx_room_status` (`room_id`, `status`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '直播连麦申请';
