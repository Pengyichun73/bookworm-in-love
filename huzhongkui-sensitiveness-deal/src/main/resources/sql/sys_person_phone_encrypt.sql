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

 Date: 10/05/2024 20:23:18
*/

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ----------------------------
-- Table structure for sys_person_phone_encrypt
-- ----------------------------
DROP TABLE IF EXISTS `sys_person_phone_encrypt`;
CREATE TABLE `sys_person_phone_encrypt`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `person_id` int NOT NULL COMMENT '关联人员信息表主键',
  `phone_key` varchar(500) CHARACTER SET utf8mb4  NOT NULL COMMENT '手机号码分词密文',
  PRIMARY KEY (`id`) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COMMENT = '人员的手机号码分词密文映射表';

SET FOREIGN_KEY_CHECKS = 1;
