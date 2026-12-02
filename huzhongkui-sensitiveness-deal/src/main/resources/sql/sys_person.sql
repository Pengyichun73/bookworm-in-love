/*
 Navicat Premium Data Transfer

 Source Server         : ts_master
 Source Server Type    : MySQL
 Source Server Version : 80029
 Source Host           : 192.168.200.150:3306
 Source Schema         : gmall_user

 Target Server Type    : MySQL
 Target Server Version : 80029
 File Encoding         : 65001

 Date: 10/05/2024 20:23:08
*/

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ----------------------------
-- Table structure for sys_person
-- ----------------------------
DROP TABLE IF EXISTS `sys_person`;
CREATE TABLE `sys_person`  (
  `id` int NOT NULL AUTO_INCREMENT,
  `user_name` varchar(255) CHARACTER SET utf8mb4  DEFAULT NULL,
  `login_no` varchar(255) CHARACTER SET utf8mb4  DEFAULT NULL,
  `phone_number` varchar(255) CHARACTER SET utf8mb4  DEFAULT NULL,
  `sex` varchar(255) CHARACTER SET utf8mb4  DEFAULT NULL,
  `id_card` varchar(255) CHARACTER SET utf8mb4  DEFAULT NULL,
  `address` varchar(255) CHARACTER SET utf8mb4  DEFAULT NULL,
  `house_number` varchar(255) CHARACTER SET utf8mb4  DEFAULT NULL,
  PRIMARY KEY (`id`) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4;

SET FOREIGN_KEY_CHECKS = 1;
