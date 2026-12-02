/*
 Navicat Premium Dump SQL

 Source Server         : tinshu_docker_mysql
 Source Server Type    : MySQL
 Source Server Version : 80030 (8.0.30)
 Source Host           : 192.168.37.130:3307
 Source Schema         : tingshu_live

 Target Server Type    : MySQL
 Target Server Version : 80030 (8.0.30)
 File Encoding         : 65001

 Date: 02/12/2026 10:34:55
*/

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ----------------------------
-- Table structure for live_room
-- ----------------------------
DROP TABLE IF EXISTS `live_room`;
CREATE TABLE `live_room`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '编号',
  `user_id` bigint NOT NULL DEFAULT 0 COMMENT '用户id',
  `cover_url` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '直播间封面',
  `live_title` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '直播标题',
  `view_count` int NOT NULL DEFAULT 0 COMMENT '当前直播场次的总访问人次',
  `status` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '直播状态:1-直播正在进行，2-直播结束',
  `tag_id` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '直播间标签id',
  `app_name` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '直播应用名称',
  `stream_name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '直播流名称',
  `expire_time` datetime NULL DEFAULT NULL COMMENT '过期时间',
  `push_url` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '推流地址',
  `play_url` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '播放地址',
  `longitude` decimal(10, 6) NULL DEFAULT NULL COMMENT '经度',
  `latitude` decimal(10, 6) NULL DEFAULT NULL COMMENT '纬度',
  `location` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '位置',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `is_deleted` tinyint NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 4 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '直播间' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of live_room
-- ----------------------------
INSERT INTO `live_room` VALUES (1, 4, 'http://139.198.127.41:9000/sph/20230522/apGJ44wEaO95052f6436389ccef57528ca10a36ec7c9.webp', '强哥的魅力', 0, NULL, '1', 'live', 'guigu4', '2023-06-24 17:02:34', 'webrtc://166120.livepush.myqcloud.com/live/guigu4?txSecret=3d4f38f182e687832324470e573cfde2&txTime=646C245D', 'webrtc://txplay.atguigu.cn/live/guigu4?txSecret=3d4f38f182e687832324470e573cfde2&txTime=646C245D', NULL, NULL, '', '2023-05-22 10:26:47', '2023-07-27 08:54:27', 0);
INSERT INTO `live_room` VALUES (3, 1, 'http://139.198.127.41:9000/sph/20230504/xIjxEEzky3G690d05340ced83bd1c16adebc1ca2ca0b.jpeg', '尚硅谷', 0, NULL, '1', 'live', 'guigu4', '2023-06-24 17:02:34', 'webrtc://166120.livepush.myqcloud.com/live/guigu4?txSecret=9ded4dc7e370c6d51deb6431510d6bb6&txTime=646DD2AA', 'webrtc://txplay.atguigu.cn/live/guigu4?txSecret=9ded4dc7e370c6d51deb6431510d6bb6&txTime=646DD2AA', 104.072750, 30.578990, '北京市立水桥', '2023-05-23 17:02:39', '2023-07-27 08:54:32', 0);

-- ----------------------------
-- Table structure for live_tag
-- ----------------------------
DROP TABLE IF EXISTS `live_tag`;
CREATE TABLE `live_tag`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '编号',
  `name` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '标签名称',
  `icon_url` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '标签图标url',
  `order_num` int NULL DEFAULT NULL COMMENT '排序',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `is_deleted` tinyint NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 6 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '直播标签' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of live_tag
-- ----------------------------
INSERT INTO `live_tag` VALUES (1, '舒压', 'http://139.198.127.41:9000/sph/20230424/%E6%96%B0%E9%B2%9C%E8%94%AC%E8%8F%9C.jpeg', NULL, '2023-05-19 14:19:58', '2023-05-19 15:23:36', 0);
INSERT INTO `live_tag` VALUES (2, '才艺', 'http://139.198.127.41:9000/sph/20230424/时令水果.jpeg', NULL, '2023-05-19 14:20:08', '2023-05-19 15:23:45', 0);
INSERT INTO `live_tag` VALUES (3, '颜值', 'http://139.198.127.41:9000/sph/20230424/肉禽蛋品.jpeg', NULL, '2023-05-19 14:51:40', '2023-05-19 15:23:51', 0);
INSERT INTO `live_tag` VALUES (4, '新秀', 'http://139.198.127.41:9000/sph/20230424/海鲜水产.jpeg', NULL, '2023-05-19 14:53:12', '2023-05-19 15:24:00', 0);
INSERT INTO `live_tag` VALUES (5, '派对', 'http://139.198.127.41:9000/sph/20230424/速食冻品.jpeg', NULL, '2023-05-19 14:53:30', '2023-05-19 15:24:07', 0);

SET FOREIGN_KEY_CHECKS = 1;
