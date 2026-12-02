/*
 Navicat Premium Dump SQL

 Source Server         : tinshu_docker_mysql
 Source Server Type    : MySQL
 Source Server Version : 80030 (8.0.30)
 Source Host           : 192.168.37.130:3307
 Source Schema         : tingshu_payment

 Target Server Type    : MySQL
 Target Server Version : 80030 (8.0.30)
 File Encoding         : 65001

 Date: 02/12/2026 10:35:06
*/

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ----------------------------
-- Table structure for payment_info
-- ----------------------------
DROP TABLE IF EXISTS `payment_info`;
CREATE TABLE `payment_info`  (
  `id` int NOT NULL AUTO_INCREMENT COMMENT '编号',
  `user_id` bigint NULL DEFAULT NULL COMMENT '用户id',
  `payment_type` char(4) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '支付类型：1301-订单 1302-充值',
  `order_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '订单号',
  `pay_way` char(4) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '付款方式：1101-微信 1102-支付宝',
  `out_trade_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '交易编号（微信或支付）',
  `amount` decimal(10, 2) NULL DEFAULT NULL COMMENT '支付金额',
  `content` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '交易内容',
  `payment_status` char(4) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '支付状态：1401-未支付 1402-已支付',
  `callback_time` datetime NULL DEFAULT NULL COMMENT '回调时间',
  `callback_content` text CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL COMMENT '回调信息',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `is_deleted` tinyint NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `uniq_order_no`(`order_no` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 93 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '付款信息表' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of payment_info
-- ----------------------------
INSERT INTO `payment_info` VALUES (89, 10, '1301', 'BGAdxaTNlWfe', '1101', NULL, 15.00, '1个月', '1401', '2025-08-18 11:36:17', '', '2025-08-18 11:36:19', '2025-08-18 11:36:19', 0);
INSERT INTO `payment_info` VALUES (90, 10, '1301', 'AmSqOARusstK', '1101', NULL, 15.00, '1个月', '1401', '2025-08-18 11:37:46', '', '2025-08-18 11:37:48', '2025-08-18 11:37:48', 0);
INSERT INTO `payment_info` VALUES (91, 10, '1301', 'BM79SX4otfM3', '1101', NULL, 15.00, '1个月', '1401', '2025-08-18 11:42:37', '', '2025-08-18 11:42:38', '2025-08-18 11:42:38', 0);
INSERT INTO `payment_info` VALUES (92, 10, '1301', 'YdgnOPPdPuFw', '1101', NULL, 15.00, '1个月', '1401', '2025-08-18 11:43:11', '', '2025-08-18 11:43:13', '2025-08-18 11:43:13', 0);

SET FOREIGN_KEY_CHECKS = 1;
