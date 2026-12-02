/*
 Navicat Premium Dump SQL

 Source Server         : tinshu_docker_mysql
 Source Server Type    : MySQL
 Source Server Version : 80030 (8.0.30)
 Source Host           : 192.168.37.130:3307
 Source Schema         : tingshu_order

 Target Server Type    : MySQL
 Target Server Version : 80030 (8.0.30)
 File Encoding         : 65001

 Date: 02/12/2026 10:35:01
*/

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ----------------------------
-- Table structure for order_derate
-- ----------------------------
DROP TABLE IF EXISTS `order_derate`;
CREATE TABLE `order_derate`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT 'ID',
  `order_id` varchar(10) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '订单id',
  `derate_type` char(4) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '0' COMMENT '订单减免类型 1405-专辑折扣 1406-VIP服务折',
  `derate_amount` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '减免金额',
  `remarks` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '备注',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `is_deleted` tinyint NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 78 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '订单减免表' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of order_derate
-- ----------------------------
INSERT INTO `order_derate` VALUES (61, '90', '1406', 5.00, 'vip套餐优惠', '2025-08-10 10:23:48', '2025-08-10 10:23:48', 0);
INSERT INTO `order_derate` VALUES (62, '91', '1406', 5.00, 'vip套餐优惠', '2025-08-10 10:28:37', '2025-08-10 10:28:37', 0);
INSERT INTO `order_derate` VALUES (63, '92', '1405', 0.00, '专辑打折了', '2025-08-10 10:41:45', '2025-08-10 10:41:45', 0);
INSERT INTO `order_derate` VALUES (64, '93', '1406', 5.00, 'vip套餐优惠', '2025-08-18 11:23:45', '2025-08-18 11:23:45', 0);
INSERT INTO `order_derate` VALUES (65, '94', '1406', 5.00, 'vip套餐优惠', '2025-08-18 11:27:17', '2025-08-18 11:27:17', 0);
INSERT INTO `order_derate` VALUES (66, '95', '1406', 5.00, 'vip套餐优惠', '2025-08-18 11:28:32', '2025-08-18 11:28:32', 0);
INSERT INTO `order_derate` VALUES (67, '96', '1406', 5.00, 'vip套餐优惠', '2025-08-18 11:30:54', '2025-08-18 11:30:54', 0);
INSERT INTO `order_derate` VALUES (68, '97', '1406', 5.00, 'vip套餐优惠', '2025-08-18 11:33:22', '2025-08-18 11:33:22', 0);
INSERT INTO `order_derate` VALUES (69, '98', '1406', 5.00, 'vip套餐优惠', '2025-08-18 11:36:18', '2025-08-18 11:36:18', 0);
INSERT INTO `order_derate` VALUES (70, '99', '1406', 5.00, 'vip套餐优惠', '2025-08-18 11:37:47', '2025-08-18 11:37:47', 0);
INSERT INTO `order_derate` VALUES (71, '100', '1406', 5.00, 'vip套餐优惠', '2025-08-18 11:42:37', '2025-08-18 11:42:37', 0);
INSERT INTO `order_derate` VALUES (72, '101', '1406', 5.00, 'vip套餐优惠', '2025-08-18 11:43:13', '2025-08-18 11:43:13', 0);
INSERT INTO `order_derate` VALUES (76, '105', '1406', 5.00, 'vip套餐优惠', '2025-08-22 14:34:09', '2025-08-22 14:34:09', 0);

-- ----------------------------
-- Table structure for order_detail
-- ----------------------------
DROP TABLE IF EXISTS `order_detail`;
CREATE TABLE `order_detail`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT 'ID',
  `order_id` varchar(10) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '订单id',
  `item_id` bigint NOT NULL COMMENT '付费项目id',
  `item_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '付费项目名称',
  `item_url` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '付费项目图片url',
  `item_price` decimal(10, 2) NULL DEFAULT NULL COMMENT '付费项目价格',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `is_deleted` tinyint NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 210 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '订单明细' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of order_detail
-- ----------------------------
INSERT INTO `order_detail` VALUES (193, '90', 1, '1个月', 'http://192.168.37.130:9000/tingshu/5ef6c73d42037fc8cc97c7785f4ffb95.jpeg', 20.00, '2025-08-10 10:23:48', '2025-08-10 10:23:48', 0);
INSERT INTO `order_detail` VALUES (194, '91', 1, '1个月', 'http://192.168.37.130:9000/tingshu/5ef6c73d42037fc8cc97c7785f4ffb95.jpeg', 20.00, '2025-08-10 10:28:37', '2025-08-10 10:28:37', 0);
INSERT INTO `order_detail` VALUES (195, '92', 24, '带着音乐去旅行|缓解焦虑 舒缓心情 寻找生活乐趣', 'https://imagev2.xmcdn.com/group78/M0A/99/AB/wKgO4F5zHqfj483DAAFqCKMcL1o584.jpg', 100.00, '2025-08-10 10:41:45', '2025-08-10 10:41:45', 0);
INSERT INTO `order_detail` VALUES (196, '93', 1, '1个月', 'http://192.168.37.130:9000/tingshu/5ef6c73d42037fc8cc97c7785f4ffb95.jpeg', 20.00, '2025-08-18 11:23:45', '2025-08-18 11:23:45', 0);
INSERT INTO `order_detail` VALUES (197, '94', 1, '1个月', 'http://192.168.37.130:9000/tingshu/5ef6c73d42037fc8cc97c7785f4ffb95.jpeg', 20.00, '2025-08-18 11:27:17', '2025-08-18 11:27:17', 0);
INSERT INTO `order_detail` VALUES (198, '95', 1, '1个月', 'http://192.168.37.130:9000/tingshu/5ef6c73d42037fc8cc97c7785f4ffb95.jpeg', 20.00, '2025-08-18 11:28:32', '2025-08-18 11:28:32', 0);
INSERT INTO `order_detail` VALUES (199, '96', 1, '1个月', 'http://192.168.37.130:9000/tingshu/5ef6c73d42037fc8cc97c7785f4ffb95.jpeg', 20.00, '2025-08-18 11:30:54', '2025-08-18 11:30:54', 0);
INSERT INTO `order_detail` VALUES (200, '97', 1, '1个月', 'http://192.168.37.130:9000/tingshu/5ef6c73d42037fc8cc97c7785f4ffb95.jpeg', 20.00, '2025-08-18 11:33:22', '2025-08-18 11:33:22', 0);
INSERT INTO `order_detail` VALUES (201, '98', 1, '1个月', 'http://192.168.37.130:9000/tingshu/5ef6c73d42037fc8cc97c7785f4ffb95.jpeg', 20.00, '2025-08-18 11:36:18', '2025-08-18 11:36:18', 0);
INSERT INTO `order_detail` VALUES (202, '99', 1, '1个月', 'http://192.168.37.130:9000/tingshu/5ef6c73d42037fc8cc97c7785f4ffb95.jpeg', 20.00, '2025-08-18 11:37:47', '2025-08-18 11:37:47', 0);
INSERT INTO `order_detail` VALUES (203, '100', 1, '1个月', 'http://192.168.37.130:9000/tingshu/5ef6c73d42037fc8cc97c7785f4ffb95.jpeg', 20.00, '2025-08-18 11:42:37', '2025-08-18 11:42:37', 0);
INSERT INTO `order_detail` VALUES (204, '101', 1, '1个月', 'http://192.168.37.130:9000/tingshu/5ef6c73d42037fc8cc97c7785f4ffb95.jpeg', 20.00, '2025-08-18 11:43:13', '2025-08-18 11:43:13', 0);
INSERT INTO `order_detail` VALUES (208, '105', 1, '1个月', 'http://192.168.37.130:9000/tingshu/5ef6c73d42037fc8cc97c7785f4ffb95.jpeg', 20.00, '2025-08-22 14:34:09', '2025-08-22 14:34:09', 0);

-- ----------------------------
-- Table structure for order_info
-- ----------------------------
DROP TABLE IF EXISTS `order_info`;
CREATE TABLE `order_info`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT 'ID',
  `user_id` bigint NOT NULL DEFAULT 0 COMMENT '用户ID',
  `order_title` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '订单标题',
  `order_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '订单号',
  `order_status` char(4) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '0901' COMMENT '订单状态：0901-未支付 0902-已支付 0903-已取消',
  `original_amount` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '订单原始金额',
  `derate_amount` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '减免总金额',
  `order_amount` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '订单总价',
  `item_type` char(4) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '1' COMMENT '付款项目类型: 1001-专辑 1002-声音 1003-vip会员',
  `pay_way` char(4) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '1' COMMENT '支付方式：1101-微信 1102-支付宝 1103-账户余额',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `is_deleted` tinyint NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uniq_order_no`(`order_no` ASC) USING BTREE,
  INDEX `idx_user_id`(`user_id` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 107 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '订单信息' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of order_info
-- ----------------------------
INSERT INTO `order_info` VALUES (90, 10, '1个月', 'HOKVKo7gBbNq', '0902', 0.00, 5.00, 15.00, '1003', '1103', '2025-08-10 10:23:48', '2025-08-10 10:23:48', 0);
INSERT INTO `order_info` VALUES (91, 10, '1个月', 'OkUas5bj3Go0', '0902', 0.00, 5.00, 15.00, '1003', '1103', '2025-08-10 10:28:37', '2025-08-10 10:28:37', 0);
INSERT INTO `order_info` VALUES (92, 10, '带着音乐去旅行|缓解焦虑 舒缓心情 寻找生活乐趣', 'VIFrlUir5VrR', '0902', 0.00, 0.00, 100.00, '1001', '1103', '2025-08-10 10:41:45', '2025-08-10 10:41:45', 0);
INSERT INTO `order_info` VALUES (93, 10, '1个月', 'UdCUb2FqYxSa', '0903', 0.00, 5.00, 15.00, '1003', '1101', '2025-08-18 11:23:45', '2025-08-18 11:24:45', 0);
INSERT INTO `order_info` VALUES (94, 10, '1个月', 'DBezitOc7gG6', '0903', 0.00, 5.00, 15.00, '1003', '1101', '2025-08-18 11:27:17', '2025-08-18 11:28:17', 0);
INSERT INTO `order_info` VALUES (95, 10, '1个月', '0nZvFtVzF3PU', '0903', 0.00, 5.00, 15.00, '1003', '1101', '2025-08-18 11:28:32', '2025-08-18 11:29:32', 0);
INSERT INTO `order_info` VALUES (96, 10, '1个月', 'IoMUGsSUZrTT', '0903', 0.00, 5.00, 15.00, '1003', '1101', '2025-08-18 11:30:54', '2025-08-18 11:31:54', 0);
INSERT INTO `order_info` VALUES (97, 10, '1个月', '53jy4OTUtrXP', '0903', 0.00, 5.00, 15.00, '1003', '1101', '2025-08-18 11:33:22', '2025-08-18 11:34:22', 0);
INSERT INTO `order_info` VALUES (98, 10, '1个月', 'BGAdxaTNlWfe', '0903', 0.00, 5.00, 15.00, '1003', '1101', '2025-08-18 11:36:18', '2025-08-18 11:37:18', 0);
INSERT INTO `order_info` VALUES (99, 10, '1个月', 'AmSqOARusstK', '0903', 0.00, 5.00, 15.00, '1003', '1101', '2025-08-18 11:37:47', '2025-08-18 11:38:47', 0);
INSERT INTO `order_info` VALUES (100, 10, '1个月', 'BM79SX4otfM3', '0903', 0.00, 5.00, 15.00, '1003', '1101', '2025-08-18 11:42:37', '2025-08-18 11:43:37', 0);
INSERT INTO `order_info` VALUES (101, 10, '1个月', 'YdgnOPPdPuFw', '0903', 0.00, 5.00, 15.00, '1003', '1101', '2025-08-18 11:43:13', '2025-08-18 11:44:13', 0);
INSERT INTO `order_info` VALUES (105, 10, '1个月', 'X7OPvpA4z0p3', '0902', 0.00, 5.00, 15.00, '1003', '1103', '2025-08-22 14:34:09', '2025-08-22 14:34:13', 0);

-- ----------------------------
-- Table structure for t_local_msg
-- ----------------------------
DROP TABLE IF EXISTS `t_local_msg`;
CREATE TABLE `t_local_msg`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `msg_content` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '消息内容',
  `status` int NULL DEFAULT NULL COMMENT '消息状态',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 10 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '本地消息表' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of t_local_msg
-- ----------------------------
INSERT INTO `t_local_msg` VALUES (2, 'HOKVKo7gBbNq', 1, '2025-08-10 10:23:48', '2025-08-10 10:23:48');
INSERT INTO `t_local_msg` VALUES (3, 'OkUas5bj3Go0', 1, '2025-08-10 10:28:37', '2025-08-10 10:28:37');
INSERT INTO `t_local_msg` VALUES (4, 'VIFrlUir5VrR', 1, '2025-08-10 10:41:45', '2025-08-10 10:41:45');
INSERT INTO `t_local_msg` VALUES (8, 'X7OPvpA4z0p3', 1, '2025-08-22 14:33:55', '2025-08-22 14:33:55');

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

SET FOREIGN_KEY_CHECKS = 1;
