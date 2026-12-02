-- 网页账号注册/登录与微信/QQ 开放平台扫码登录表结构变更
-- 仅针对 tingshu_user 库执行；不删除已有测试用户，不写入敏感密钥。

USE `tingshu_user`;

-- 1. 扩展密码字段以容纳 PBKDF2/BCrypt 哈希，并新增网页登录用户名字段
ALTER TABLE `user_info`
    MODIFY COLUMN `password` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '密码哈希',
    ADD COLUMN `username` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '网页登录用户名' AFTER `id`;

-- 规范化历史空串手机号，避免唯一索引冲突
UPDATE `user_info` SET `phone` = NULL WHERE `phone` = '';

ALTER TABLE `user_info`
    ADD UNIQUE INDEX `uniq_username` (`username` ASC) USING BTREE,
    ADD UNIQUE INDEX `uniq_phone` (`phone` ASC) USING BTREE;

-- 2. 第三方网页扫码登录绑定表（支持 wechat 开放平台网站应用 / qq 互联网站应用）
CREATE TABLE IF NOT EXISTS `user_oauth_binding` (
    `id` bigint NOT NULL AUTO_INCREMENT COMMENT 'ID',
    `user_id` bigint NOT NULL COMMENT '关联 user_info.id',
    `provider` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '第三方平台: wechat / qq',
    `open_id` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '第三方平台 openId',
    `union_id` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '第三方平台 unionId',
    `nickname` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '授权昵称快照',
    `avatar_url` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '授权头像快照',
    `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `is_deleted` tinyint NOT NULL DEFAULT 0 COMMENT '逻辑删除',
    PRIMARY KEY (`id`) USING BTREE,
    UNIQUE INDEX `uniq_provider_open_id` (`provider` ASC, `open_id` ASC) USING BTREE,
    UNIQUE INDEX `uniq_user_provider` (`user_id` ASC, `provider` ASC) USING BTREE,
    INDEX `idx_user_id` (`user_id` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '第三方网页登录绑定' ROW_FORMAT = Dynamic;
