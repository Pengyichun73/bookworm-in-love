/*
 Navicat Premium Dump SQL

 Source Server         : tinshu_docker_mysql
 Source Server Type    : MySQL
 Source Server Version : 80030 (8.0.30)
 Source Host           : 192.168.37.130:3307
 Source Schema         : tingshu_dispatch

 Target Server Type    : MySQL
 Target Server Version : 80030 (8.0.30)
 File Encoding         : 65001

 Date: 02/12/2026 10:34:49
*/

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ----------------------------
-- Table structure for xxl_job_log
-- ----------------------------
DROP TABLE IF EXISTS `xxl_job_log`;
CREATE TABLE `xxl_job_log`  (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `job_id` bigint NOT NULL DEFAULT 0 COMMENT '任务id',
  `status` int NOT NULL DEFAULT 1 COMMENT '任务状态    0：失败    1：成功',
  `error` text CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL COMMENT '失败信息',
  `times` int NOT NULL DEFAULT 0 COMMENT '耗时(单位：毫秒)',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `is_deleted` tinyint NOT NULL DEFAULT 0 COMMENT '删除标记（0:不可用 1:可用）',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_job_config_id`(`job_id` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 15 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of xxl_job_log
-- ----------------------------
INSERT INTO `xxl_job_log` VALUES (5, 0, 0, '远程查询出现了异常', 80, '2025-08-20 11:58:31', '2025-08-20 11:58:31', 0);
INSERT INTO `xxl_job_log` VALUES (6, 0, 0, '更新vip状况出现了异常', 87, '2025-08-20 16:19:40', '2025-08-20 16:19:40', 0);
INSERT INTO `xxl_job_log` VALUES (7, 0, 0, '更新vip状况出现了异常', 2, '2025-08-20 16:19:50', '2025-08-20 16:19:50', 0);
INSERT INTO `xxl_job_log` VALUES (8, 0, 0, '更新排行榜出现了异常', 16, '2025-08-20 16:19:52', '2025-08-20 16:19:52', 0);
INSERT INTO `xxl_job_log` VALUES (9, 0, 0, '更新vip状况出现了异常', 1, '2025-08-20 16:20:00', '2025-08-20 16:20:00', 0);
INSERT INTO `xxl_job_log` VALUES (10, 0, 0, '更新vip状况出现了异常', 1, '2025-08-20 16:20:11', '2025-08-20 16:20:11', 0);
INSERT INTO `xxl_job_log` VALUES (11, 0, 0, '更新排行榜出现了异常', 1, '2025-08-20 16:20:12', '2025-08-20 16:20:12', 0);
INSERT INTO `xxl_job_log` VALUES (12, 0, 0, '更新vip状况出现了异常', 1, '2025-08-20 16:20:20', '2025-08-20 16:20:20', 0);
INSERT INTO `xxl_job_log` VALUES (13, 0, 0, '更新vip状况出现了异常', 1, '2025-08-20 16:20:30', '2025-08-20 16:20:30', 0);
INSERT INTO `xxl_job_log` VALUES (14, 0, 0, '更新排行榜出现了异常', 2, '2025-08-20 16:20:32', '2025-08-20 16:20:32', 0);

SET FOREIGN_KEY_CHECKS = 1;
