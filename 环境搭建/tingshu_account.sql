/*
 Navicat Premium Dump SQL

 Source Server         : tinshu_docker_mysql
 Source Server Type    : MySQL
 Source Server Version : 80030 (8.0.30)
 Source Host           : 192.168.37.130:3307
 Source Schema         : tingshu_account

 Target Server Type    : MySQL
 Target Server Version : 80030 (8.0.30)
 File Encoding         : 65001

 Date: 02/12/2026 10:34:32
*/

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ----------------------------
-- Table structure for recharge_info
-- ----------------------------
DROP TABLE IF EXISTS `recharge_info`;
CREATE TABLE `recharge_info`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT 'ID',
  `user_id` bigint NOT NULL DEFAULT 0 COMMENT '用户ID',
  `order_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '充值订单编号',
  `recharge_status` char(4) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '0' COMMENT '充值状态：0901-未支付 0902-已支付 0903-已取消',
  `recharge_amount` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '充值金额',
  `pay_way` char(4) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '1' COMMENT '支付方式：1101-微信 1102-支付宝',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `is_deleted` tinyint NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uniq_trade_no`(`order_no` ASC) USING BTREE,
  INDEX `idx_user_id`(`user_id` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 37 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '充值信息' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of recharge_info
-- ----------------------------

-- ----------------------------
-- Table structure for undo_log
-- ----------------------------
DROP TABLE IF EXISTS `undo_log`;
CREATE TABLE `undo_log`  (
  `branch_id` bigint NOT NULL COMMENT 'branch transaction id',
  `xid` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT 'global transaction id',
  `context` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT 'undo_log context,such as serialization',
  `rollback_info` longblob NOT NULL COMMENT 'rollback info',
  `log_status` int NOT NULL COMMENT '0:normal status,1:defense status',
  `log_created` datetime(6) NOT NULL COMMENT 'create datetime',
  `log_modified` datetime(6) NOT NULL COMMENT 'modify datetime',
  UNIQUE INDEX `ux_undo_log`(`xid` ASC, `branch_id` ASC) USING BTREE,
  INDEX `ix_log_created`(`log_created` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = 'AT transaction mode undo table' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of undo_log
-- ----------------------------

-- ----------------------------
-- Table structure for user_account
-- ----------------------------
DROP TABLE IF EXISTS `user_account`;
CREATE TABLE `user_account`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '编号',
  `user_id` bigint NOT NULL DEFAULT 0 COMMENT '用户id',
  `total_amount` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '账户总金额',
  `lock_amount` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '锁定金额',
  `available_amount` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '可用金额',
  `total_income_amount` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '总收入',
  `total_pay_amount` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '总支出',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `is_deleted` tinyint NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uniq_user_id`(`user_id` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 5 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '用户账户' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of user_account
-- ----------------------------
INSERT INTO `user_account` VALUES (1, 1, 0.00, 0.00, 0.00, 0.00, 0.00, '2023-03-24 16:35:48', '2023-07-27 08:55:14', 0);
INSERT INTO `user_account` VALUES (4, 10, 1840.00, 0.00, 1840.00, 0.00, 160.00, '2025-06-06 11:24:51', '2025-08-22 14:34:11', 0);

-- ----------------------------
-- Table structure for user_account_detail
-- ----------------------------
DROP TABLE IF EXISTS `user_account_detail`;
CREATE TABLE `user_account_detail`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '编号',
  `user_id` bigint NOT NULL COMMENT '用户id',
  `title` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '交易标题',
  `trade_type` varchar(10) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '交易类型：1201-充值 1202-锁定 1203-解锁 1204-消费',
  `amount` decimal(16, 2) NOT NULL DEFAULT 0.00 COMMENT '金额',
  `order_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '订单编号',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `is_deleted` varchar(2) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_user_id`(`user_id` ASC) USING BTREE,
  INDEX `idx_order_no`(`order_no` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 34 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '用户账户明细' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of user_account_detail
-- ----------------------------
INSERT INTO `user_account_detail` VALUES (6, 10, '锁定：1个月', '1202', 15.00, 'HOKVKo7gBbNq', '2025-08-10 10:23:48', '2025-08-10 10:23:48', '0');
INSERT INTO `user_account_detail` VALUES (7, 10, '消费：1个月', '1204', 15.00, 'HOKVKo7gBbNq', '2025-08-10 10:23:48', '2025-08-10 10:23:48', '0');
INSERT INTO `user_account_detail` VALUES (8, 10, '锁定：1个月', '1202', 15.00, 'OkUas5bj3Go0', '2025-08-10 10:28:37', '2025-08-10 10:28:37', '0');
INSERT INTO `user_account_detail` VALUES (9, 10, '消费：1个月', '1204', 15.00, 'OkUas5bj3Go0', '2025-08-10 10:28:37', '2025-08-10 10:28:37', '0');
INSERT INTO `user_account_detail` VALUES (10, 10, '锁定：带着音乐去旅行|缓解焦虑 舒缓心情 寻找生活乐趣', '1202', 100.00, 'VIFrlUir5VrR', '2025-08-10 10:41:45', '2025-08-10 10:41:45', '0');
INSERT INTO `user_account_detail` VALUES (11, 10, '消费：带着音乐去旅行|缓解焦虑 舒缓心情 寻找生活乐趣', '1204', 100.00, 'VIFrlUir5VrR', '2025-08-10 10:41:45', '2025-08-10 10:41:45', '0');
INSERT INTO `user_account_detail` VALUES (14, 10, '锁定：1个月', '1202', 15.00, 'SCBvjoNbPqPt', '2025-08-22 12:47:23', '2025-08-22 12:47:23', '0');
INSERT INTO `user_account_detail` VALUES (15, 10, '消费：1个月', '1204', 15.00, 'SCBvjoNbPqPt', '2025-08-22 12:49:21', '2025-08-22 12:49:21', '0');
INSERT INTO `user_account_detail` VALUES (31, 10, '锁定：1个月', '1202', 15.00, 'X7OPvpA4z0p3', '2025-08-22 14:33:45', '2025-08-22 14:33:45', '0');
INSERT INTO `user_account_detail` VALUES (32, 10, '消费：1个月', '1204', 15.00, 'X7OPvpA4z0p3', '2025-08-22 14:34:11', '2025-08-22 14:34:11', '0');

SET FOREIGN_KEY_CHECKS = 1;
