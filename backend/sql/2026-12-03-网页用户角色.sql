USE `tingshu_user`;

CREATE TABLE IF NOT EXISTS `user_role` (
    `user_id` bigint NOT NULL,
    `role_code` varchar(32) NOT NULL,
    `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`user_id`, `role_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='网页用户角色';
