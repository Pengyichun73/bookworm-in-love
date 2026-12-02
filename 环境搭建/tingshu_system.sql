/*
 Navicat Premium Dump SQL

 Source Server         : tinshu_docker_mysql
 Source Server Type    : MySQL
 Source Server Version : 80030 (8.0.30)
 Source Host           : 192.168.37.130:3307
 Source Schema         : tingshu_system

 Target Server Type    : MySQL
 Target Server Version : 80030 (8.0.30)
 File Encoding         : 65001

 Date: 02/12/2026 10:35:12
*/

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ----------------------------
-- Table structure for sys_dept
-- ----------------------------
DROP TABLE IF EXISTS `sys_dept`;
CREATE TABLE `sys_dept`  (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '部门名称',
  `parent_id` bigint NULL DEFAULT 0 COMMENT '上级部门id',
  `tree_path` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT ',' COMMENT '树结构',
  `sort_value` int NULL DEFAULT 1 COMMENT '排序',
  `leader` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '负责人',
  `phone` varchar(11) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '电话',
  `status` tinyint(1) NULL DEFAULT 1 COMMENT '状态（1正常 0停用）',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `update_time` timestamp NULL DEFAULT NULL ON UPDATE CURRENT_TIMESTAMP,
  `is_deleted` tinyint NOT NULL DEFAULT 0 COMMENT '删除标记（0:不可用 1:可用）',
  PRIMARY KEY (`id`) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 2020 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '组织机构' ROW_FORMAT = COMPACT;

-- ----------------------------
-- Records of sys_dept
-- ----------------------------
INSERT INTO `sys_dept` VALUES (1, '硅谷集团有限公司', 0, ',1,', 1, '张老师', '15659090912', 1, '2022-05-24 16:13:13', '2023-06-06 15:49:37', 0);
INSERT INTO `sys_dept` VALUES (10, '北京校区', 1, ',1,10,', 1, '李老师', '18790007789', 1, '2022-05-24 16:13:15', '2022-05-24 16:13:15', 0);
INSERT INTO `sys_dept` VALUES (20, '上海校区', 1, ',1,20,', 1, '王老师', '15090987678', 1, '2022-05-25 14:02:25', '2022-05-25 14:02:25', 0);
INSERT INTO `sys_dept` VALUES (30, '深圳校区', 1, ',1,30,', 1, '李老师', '15090987678', 1, '2022-05-25 14:02:24', '2022-05-25 14:02:24', 0);
INSERT INTO `sys_dept` VALUES (1010, '教学部分', 10, ',1,10,1010,', 1, '李老师', '15090987678', 1, '2022-05-25 14:02:24', '2022-05-25 14:02:24', 0);
INSERT INTO `sys_dept` VALUES (1020, '运营部门', 10, ',1,10,1020,', 1, '王老师', '15090987678', 1, '2022-05-25 14:02:29', '2022-05-25 14:02:29', 0);
INSERT INTO `sys_dept` VALUES (1021, 'Java学科', 1010, ',1,10,1010,1021,', 1, '王老师', '15090987678', 1, '2022-05-24 16:13:31', '2022-05-24 16:13:31', 0);
INSERT INTO `sys_dept` VALUES (1022, '大数据学科', 1010, ',1,10,1010,1022,', 1, '王老师', '15090987678', 1, '2022-05-25 14:02:22', '2022-05-25 14:02:22', 0);
INSERT INTO `sys_dept` VALUES (1024, '前端学科', 1010, ',1,10,1010,1024,', 1, '李老师', '15090987678', 1, '2022-05-25 14:02:22', '2022-05-25 14:02:22', 0);
INSERT INTO `sys_dept` VALUES (1025, '客服', 1020, ',1,10,1020,1025,', 1, '李老师', '15090987678', 1, '2022-05-25 14:02:23', '2022-05-25 14:02:23', 0);
INSERT INTO `sys_dept` VALUES (1026, '网站推广', 1020, ',1,10,1020,1026,', 1, '王老师', '15090987678', 1, '2023-04-21 11:24:00', '2023-04-21 11:24:00', 0);
INSERT INTO `sys_dept` VALUES (1027, '线下运营', 1020, ',1,10,1020,1027,', 1, '李老师', '15090987678', 1, '2022-05-25 14:02:26', '2022-05-25 14:02:26', 0);
INSERT INTO `sys_dept` VALUES (1028, '设计', 1020, ',1,10,1020,1028,', 1, '李老师', '15090987678', 1, '2022-05-25 14:02:27', '2022-05-25 14:02:27', 0);
INSERT INTO `sys_dept` VALUES (2012, '教学部门', 20, ',1,20,2012,', 1, '王老师', '18909890765', 1, '2022-05-24 16:13:51', '2022-05-24 16:13:51', 0);
INSERT INTO `sys_dept` VALUES (2013, '教学部门', 30, ',1,30,2013,', 1, '李老师', '18567867895', 1, '2022-05-24 16:13:50', '2022-05-24 16:13:50', 0);
INSERT INTO `sys_dept` VALUES (2016, 'Java学科', 2012, ',1,20,2012,2012,', 1, '张老师', '15090909909', 1, '2022-05-25 10:51:12', '2022-05-25 10:51:12', 0);
INSERT INTO `sys_dept` VALUES (2017, '大数据学科', 2012, ',1,20,2012,2012,', 1, '李老师', '15090980989', 1, '2022-05-27 09:11:54', NULL, 0);
INSERT INTO `sys_dept` VALUES (2018, '测试22', 1, ',1,1,', 1, '测试22', '12322', 1, '2022-05-24 16:13:13', '2023-05-27 09:40:03', 0);
INSERT INTO `sys_dept` VALUES (2019, '测试2', 1, ',1,1,', 1, '测试2', '123', 1, '2023-05-27 09:39:47', '2023-05-27 09:39:47', 1);

-- ----------------------------
-- Table structure for sys_login_log
-- ----------------------------
DROP TABLE IF EXISTS `sys_login_log`;
CREATE TABLE `sys_login_log`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '访问ID',
  `username` varchar(50) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci NULL DEFAULT '' COMMENT '用户账号',
  `ipaddr` varchar(128) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci NULL DEFAULT '' COMMENT '登录IP地址',
  `status` tinyint(1) NULL DEFAULT 0 COMMENT '登录状态（0成功 1失败）',
  `msg` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci NULL DEFAULT '' COMMENT '提示信息',
  `access_time` datetime NULL DEFAULT NULL COMMENT '访问时间',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `update_time` timestamp NULL DEFAULT NULL ON UPDATE CURRENT_TIMESTAMP,
  `is_deleted` tinyint NOT NULL DEFAULT 0 COMMENT '删除标记（0:不可用 1:可用）',
  PRIMARY KEY (`id`) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 13 CHARACTER SET = utf8mb3 COLLATE = utf8mb3_general_ci COMMENT = '系统访问记录' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of sys_login_log
-- ----------------------------
INSERT INTO `sys_login_log` VALUES (1, 'admin', '0:0:0:0:0:0:0:1', 1, '登录成功', NULL, '2022-06-10 11:24:14', NULL, 0);
INSERT INTO `sys_login_log` VALUES (2, 'admin', '127.0.0.1', 1, '登录成功', NULL, '2022-06-10 11:53:43', NULL, 0);
INSERT INTO `sys_login_log` VALUES (3, 'wanggang', '0:0:0:0:0:0:0:1', 1, '登录成功', NULL, '2023-04-21 11:29:37', NULL, 0);
INSERT INTO `sys_login_log` VALUES (4, 'admin', '117.173.208.179', 1, '登录成功', NULL, '2023-05-23 09:12:31', NULL, 0);
INSERT INTO `sys_login_log` VALUES (5, 'admin', '117.173.208.179', 1, '登录成功', NULL, '2023-05-23 09:12:44', NULL, 0);
INSERT INTO `sys_login_log` VALUES (6, 'admin', '117.173.208.179', 1, '登录成功', NULL, '2023-05-23 09:17:18', NULL, 0);
INSERT INTO `sys_login_log` VALUES (7, 'admin', '117.173.208.179', 1, '登录成功', NULL, '2023-05-23 09:23:58', NULL, 0);
INSERT INTO `sys_login_log` VALUES (8, 'admin', '117.173.208.179', 1, '登录成功', NULL, '2023-05-23 09:27:41', NULL, 0);
INSERT INTO `sys_login_log` VALUES (9, 'admin', '117.173.64.167', 1, '登录成功', NULL, '2023-05-31 11:10:50', NULL, 0);
INSERT INTO `sys_login_log` VALUES (10, 'admin', '117.173.64.167', 1, '登录成功', NULL, '2023-05-31 11:15:00', NULL, 0);
INSERT INTO `sys_login_log` VALUES (11, 'admin', '117.173.64.167', 1, '登录成功', NULL, '2023-05-31 11:21:41', NULL, 0);
INSERT INTO `sys_login_log` VALUES (12, 'admin', '154.9.225.83', 1, '登录成功', NULL, '2023-06-02 17:14:51', NULL, 0);

-- ----------------------------
-- Table structure for sys_menu
-- ----------------------------
DROP TABLE IF EXISTS `sys_menu`;
CREATE TABLE `sys_menu`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '编号',
  `parent_id` bigint NOT NULL DEFAULT 0 COMMENT '所属上级',
  `name` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '名称',
  `type` tinyint NOT NULL DEFAULT 0 COMMENT '类型(0:目录,1:菜单,2:按钮)',
  `path` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '路由地址',
  `component` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '组件路径',
  `perms` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '权限标识',
  `icon` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '图标',
  `sort_value` int NULL DEFAULT NULL COMMENT '排序',
  `active_menu` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '高亮的 path',
  `is_hide` tinyint(1) NOT NULL DEFAULT 0,
  `status` tinyint NULL DEFAULT NULL COMMENT '状态(0:禁止,1:正常)',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `is_deleted` tinyint NOT NULL DEFAULT 0 COMMENT '删除标记（0:不可用 1:可用）',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_parent_id`(`parent_id` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 63 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '菜单表' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of sys_menu
-- ----------------------------
INSERT INTO `sys_menu` VALUES (2, 0, '系统管理', 0, '/system/user', '', NULL, 'Setting', 1, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-31 11:26:20', 0);
INSERT INTO `sys_menu` VALUES (3, 2, '用户管理', 1, '/system/user', '/system/user/user', '', 'UserFilled', 1, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-31 11:26:43', 0);
INSERT INTO `sys_menu` VALUES (4, 2, '角色管理', 1, '/system/role', '/system/role/role', '', 'UserFilled', 2, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-31 11:26:55', 0);
INSERT INTO `sys_menu` VALUES (5, 2, '菜单管理', 1, '/system/permission', '/system/permission/permission', '', 'Menu', 3, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-31 11:27:15', 0);
INSERT INTO `sys_menu` VALUES (6, 3, '查看列表', 2, NULL, NULL, 'bnt.sysUser.list', NULL, 1, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-31 11:33:44', 0);
INSERT INTO `sys_menu` VALUES (7, 3, '添加', 2, NULL, NULL, 'bnt.sysUser.add', NULL, 1, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-26 15:09:18', 0);
INSERT INTO `sys_menu` VALUES (8, 3, '修改', 2, NULL, NULL, 'bnt.sysUser.update', NULL, 1, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-26 15:09:18', 0);
INSERT INTO `sys_menu` VALUES (9, 3, '删除', 2, NULL, NULL, 'bnt.sysUser.remove', NULL, 1, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-26 15:09:19', 0);
INSERT INTO `sys_menu` VALUES (10, 4, '查看列表', 2, NULL, NULL, 'bnt.sysRole.list', NULL, 1, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-31 11:34:23', 0);
INSERT INTO `sys_menu` VALUES (11, 4, '添加', 2, NULL, NULL, 'bnt.sysRole.add', NULL, 1, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-26 15:09:20', 0);
INSERT INTO `sys_menu` VALUES (12, 4, '修改', 2, NULL, NULL, 'bnt.sysRole.update', NULL, 1, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-26 15:09:21', 0);
INSERT INTO `sys_menu` VALUES (13, 4, '删除', 2, NULL, NULL, 'bnt.sysRole.remove', NULL, 1, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-26 15:09:21', 0);
INSERT INTO `sys_menu` VALUES (14, 5, '查看列表', 2, NULL, NULL, 'bnt.sysMenu.list', NULL, 1, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-31 11:34:37', 0);
INSERT INTO `sys_menu` VALUES (15, 5, '添加', 2, NULL, NULL, 'bnt.sysMenu.add', NULL, 1, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-26 15:09:22', 0);
INSERT INTO `sys_menu` VALUES (16, 5, '修改', 2, NULL, NULL, 'bnt.sysMenu.update', NULL, 1, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-26 15:09:22', 0);
INSERT INTO `sys_menu` VALUES (17, 5, '删除', 2, NULL, NULL, 'bnt.sysMenu.remove', NULL, 1, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-26 15:09:23', 0);
INSERT INTO `sys_menu` VALUES (18, 3, '分配角色', 2, NULL, NULL, 'bnt.sysUser.assignRole', NULL, 1, NULL, 0, 1, '2022-05-23 17:14:32', '2023-05-31 17:05:15', 1);
INSERT INTO `sys_menu` VALUES (19, 4, '分配权限', 2, 'assignAuth', 'system/sysRole/assignAuth', 'bnt.sysRole.assignAuth', NULL, 1, NULL, 1, 1, '2022-05-23 17:18:14', '2023-05-31 16:15:36', 1);
INSERT INTO `sys_menu` VALUES (20, 2, '部门管理', 1, '/system/department', '/system/department/department', '', 'Menu', 4, NULL, 0, 1, '2022-05-24 10:07:05', '2023-05-31 11:27:52', 0);
INSERT INTO `sys_menu` VALUES (21, 20, '查看列表', 2, NULL, NULL, 'bnt.sysDept.list', NULL, 1, NULL, 0, 1, '2022-05-24 10:07:44', '2023-05-31 11:34:47', 0);
INSERT INTO `sys_menu` VALUES (22, 2, '岗位管理', 1, '/system/post', '/system/post/post', '', 'Menu', 5, NULL, 0, 1, '2022-05-24 10:25:30', '2023-05-31 11:28:07', 0);
INSERT INTO `sys_menu` VALUES (23, 22, '查看列表', 2, NULL, NULL, 'bnt.sysPost.list', NULL, 1, NULL, 0, 1, '2022-05-24 10:25:45', '2023-05-31 11:35:00', 0);
INSERT INTO `sys_menu` VALUES (24, 20, '添加', 2, NULL, NULL, 'bnt.sysDept.add', NULL, 1, NULL, 0, 1, '2022-05-25 15:31:27', '2023-05-26 15:09:26', 0);
INSERT INTO `sys_menu` VALUES (25, 20, '修改', 2, NULL, NULL, 'bnt.sysDept.update', NULL, 1, NULL, 0, 1, '2022-05-25 15:31:41', '2023-05-26 15:09:26', 0);
INSERT INTO `sys_menu` VALUES (26, 20, '删除', 2, NULL, NULL, 'bnt.sysDept.remove', NULL, 1, NULL, 0, 1, '2022-05-25 15:31:59', '2023-05-26 15:09:27', 0);
INSERT INTO `sys_menu` VALUES (27, 22, '添加', 2, NULL, NULL, 'bnt.sysPost.add', NULL, 1, NULL, 0, 1, '2022-05-25 15:32:44', '2023-05-26 15:09:27', 0);
INSERT INTO `sys_menu` VALUES (28, 22, '修改', 2, NULL, NULL, 'bnt.sysPost.update', NULL, 1, NULL, 0, 1, '2022-05-25 15:32:58', '2023-05-26 15:09:27', 0);
INSERT INTO `sys_menu` VALUES (29, 22, '删除', 2, NULL, NULL, 'bnt.sysPost.remove', NULL, 1, NULL, 0, 1, '2022-05-25 15:33:11', '2023-05-26 15:09:28', 0);
INSERT INTO `sys_menu` VALUES (30, 34, '操作日志', 1, '/system/log/operationLog', '/system/log/operationLog/operationLog', '', 'DocumentRemove', 7, NULL, 0, 1, '2022-05-26 16:09:59', '2023-05-31 11:28:52', 0);
INSERT INTO `sys_menu` VALUES (31, 30, '查看列表', 2, NULL, NULL, 'bnt.sysOperLog.list', NULL, 1, NULL, 0, 1, '2022-05-26 16:10:17', '2023-05-31 11:35:13', 0);
INSERT INTO `sys_menu` VALUES (32, 34, '登录日志', 1, '/system/log/loginLog', '/system/log/loginLog/loginLog', '', 'DocumentRemove', 8, NULL, 0, 1, '2022-05-26 16:36:13', '2023-05-31 11:29:03', 0);
INSERT INTO `sys_menu` VALUES (33, 32, '查看列表', 2, NULL, NULL, 'bnt.sysLoginLog.list', NULL, 1, NULL, 0, 1, '2022-05-26 16:36:31', '2023-05-31 11:35:21', 0);
INSERT INTO `sys_menu` VALUES (34, 2, '日志管理', 0, '/system/log', '/system/log/operationLog', '', 'Document', 6, NULL, 0, 1, '2022-05-31 13:23:07', '2023-05-31 11:28:35', 0);
INSERT INTO `sys_menu` VALUES (36, 2, '测试', 2, NULL, NULL, 'ces', NULL, 1, NULL, 0, 1, '2023-05-26 17:27:53', '2023-05-26 17:41:40', 1);
INSERT INTO `sys_menu` VALUES (37, 2, '测试', 2, NULL, NULL, 'ces', NULL, 1, NULL, 0, 1, '2023-05-26 17:30:40', '2023-05-26 17:42:06', 1);
INSERT INTO `sys_menu` VALUES (38, 2, 'bnt.sysUser.list', 2, NULL, NULL, 'bnt.sysUser.list', NULL, 1, NULL, 0, 1, '2023-05-26 17:32:30', '2023-05-26 17:42:11', 1);
INSERT INTO `sys_menu` VALUES (39, 4, 'ces', 0, NULL, 'ces1', NULL, NULL, 1, NULL, 0, 1, '2023-05-26 17:33:36', '2023-05-31 08:56:51', 1);
INSERT INTO `sys_menu` VALUES (40, 0, 'ces', 0, 'ce', 'ce', NULL, 'Aim', 1, 'ce', 0, 1, '2023-05-26 17:41:53', '2023-05-31 08:44:32', 1);
INSERT INTO `sys_menu` VALUES (41, 3, '分配角色', 2, NULL, NULL, 'bnt.sysUser.assignRole', NULL, 1, NULL, 0, 1, '2023-05-31 11:38:14', '2023-05-31 17:04:06', 0);
INSERT INTO `sys_menu` VALUES (42, 4, '分配权限', 2, NULL, NULL, 'bnt.sysRole.assignAuth', NULL, 1, NULL, 0, 1, '2023-05-31 11:40:30', '2023-05-31 16:16:00', 0);
INSERT INTO `sys_menu` VALUES (43, 4, '测试', 2, NULL, NULL, '测试', NULL, 1, NULL, 0, 1, '2023-05-31 11:43:59', '2023-05-31 11:44:42', 1);
INSERT INTO `sys_menu` VALUES (44, 4, '分配测试', 2, NULL, NULL, 'bnt.sysRole.demo', NULL, 1, NULL, 0, 1, '2023-05-31 11:45:01', '2023-05-31 11:45:11', 1);
INSERT INTO `sys_menu` VALUES (45, 0, '专辑管理', 0, '/album/albumList', NULL, NULL, 'Film', 1, NULL, 0, 1, '2023-05-31 13:59:44', '2023-05-31 13:59:44', 0);
INSERT INTO `sys_menu` VALUES (46, 45, '专辑列表', 1, '/album/albumList', '/album/albumList/albumList', NULL, 'List', 1, NULL, 0, 1, '2023-05-31 14:01:32', '2023-05-31 14:01:32', 0);
INSERT INTO `sys_menu` VALUES (47, 46, '专辑详情', 2, '/album/showAlbumDetails', '/album/albumList/showAlbumDetails', 'bnt.album.viewDetail', 'Document', 1, '/album/albumList', 1, 1, '2023-05-31 14:03:35', '2023-05-31 14:23:53', 0);
INSERT INTO `sys_menu` VALUES (48, 46, '查看专辑详情', 2, NULL, NULL, 'bnt.sysUser.viewDetail', NULL, 1, NULL, 0, 1, '2023-05-31 14:13:22', '2023-05-31 14:25:01', 1);
INSERT INTO `sys_menu` VALUES (49, 46, '通过/不通过', 2, NULL, NULL, 'bnt.album.passAndNotPass', NULL, 1, NULL, 0, 1, '2023-05-31 14:26:10', '2023-05-31 14:26:10', 0);
INSERT INTO `sys_menu` VALUES (50, 0, '订单管理', 0, '/order/orderList', '', NULL, 'DocumentCopy', 1, NULL, 0, 1, '2023-05-31 14:27:33', '2023-05-31 14:46:50', 0);
INSERT INTO `sys_menu` VALUES (51, 50, '订单列表', 0, '/order/orderList', '/order/orderList/orderList', NULL, 'List', 1, NULL, 0, 1, '2023-05-31 14:43:50', '2023-05-31 18:18:32', 0);
INSERT INTO `sys_menu` VALUES (52, 51, '订单详情', 2, '/order/showOrderDetails', '/order/orderList/showOrderDetails', 'bnt.order.viewOrderDetail', NULL, 1, NULL, 1, 1, '2023-05-31 14:45:04', '2023-05-31 14:45:04', 0);
INSERT INTO `sys_menu` VALUES (53, 0, '会员管理', 0, '/member/memberList', '', NULL, 'UserFilled', 1, NULL, 0, 1, '2023-05-31 14:46:13', '2023-06-03 18:14:58', 0);
INSERT INTO `sys_menu` VALUES (54, 53, '会员列表', 1, '/member/memberList', '/member/memberList/memberList', NULL, 'UserFilled', 1, NULL, 0, 1, '2023-05-31 14:47:31', '2023-05-31 14:47:31', 0);
INSERT INTO `sys_menu` VALUES (55, 45, '声音管理', 0, '/album/trackList', '/album/trackList/trackList', NULL, 'Headset', 1, NULL, 0, 1, '2023-05-31 14:53:48', '2023-05-31 14:57:43', 0);
INSERT INTO `sys_menu` VALUES (56, 55, '声音列表', 1, '/album/trackList', '/album/trackList/trackList', NULL, 'Headset', 1, NULL, 0, 1, '2023-05-31 14:54:16', '2023-05-31 14:54:16', 0);
INSERT INTO `sys_menu` VALUES (57, 55, '声音详情', 2, '/album/showTrackDetails', '/album/trackList/showTrackDetails', 'bnt.track.viewTrackDetail', NULL, 1, '/album/trackList', 1, 1, '2023-05-31 14:55:53', '2023-05-31 19:14:51', 1);
INSERT INTO `sys_menu` VALUES (58, 45, '分类管理', 1, '/album/category', '/album/category/category', NULL, 'Menu', 1, NULL, 0, 1, '2023-05-31 14:59:23', '2023-05-31 14:59:55', 0);
INSERT INTO `sys_menu` VALUES (59, 45, '分类属性管理', 1, '/album/categoryAttribute', '/album/categoryAttribute/categoryAttribute', NULL, 'Grid', 1, NULL, 0, 1, '2023-05-31 15:00:27', '2023-05-31 15:00:27', 0);
INSERT INTO `sys_menu` VALUES (60, 51, 'ces', 2, NULL, NULL, 'ces', NULL, 1, NULL, 0, 1, '2023-05-31 18:15:44', '2023-05-31 18:39:38', 1);
INSERT INTO `sys_menu` VALUES (61, 56, '通过/不通过', 2, NULL, '', 'bnt.track.passAndNotPass', NULL, 1, '', 0, 1, '2023-05-31 19:13:21', '2023-05-31 19:13:52', 0);
INSERT INTO `sys_menu` VALUES (62, 56, '声音详情', 2, '/album/showTrackDetails', '/album/trackList/showTrackDetails', 'bnt.track.viewTrackDetail', NULL, 1, '/album/trackList', 1, 1, '2023-05-31 19:14:42', '2023-05-31 19:14:42', 0);

-- ----------------------------
-- Table structure for sys_menu_1
-- ----------------------------
DROP TABLE IF EXISTS `sys_menu_1`;
CREATE TABLE `sys_menu_1`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '编号',
  `parent_id` bigint NOT NULL DEFAULT 0 COMMENT '所属上级',
  `name` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '名称',
  `type` tinyint NOT NULL DEFAULT 0 COMMENT '类型(0:目录,1:菜单,2:按钮)',
  `path` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '路由地址',
  `component` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '组件路径',
  `perms` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '权限标识',
  `icon` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '图标',
  `sort_value` int NULL DEFAULT NULL COMMENT '排序',
  `active_menu` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '高亮的 path',
  `is_hide` tinyint(1) NOT NULL DEFAULT 0,
  `status` tinyint NULL DEFAULT NULL COMMENT '状态(0:禁止,1:正常)',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `is_deleted` tinyint NOT NULL DEFAULT 0 COMMENT '删除标记（0:不可用 1:可用）',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_parent_id`(`parent_id` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 63 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '菜单表' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of sys_menu_1
-- ----------------------------
INSERT INTO `sys_menu_1` VALUES (2, 0, '系统管理', 0, '/system/user', '', NULL, 'Setting', 1, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-31 11:26:20', 0);
INSERT INTO `sys_menu_1` VALUES (3, 2, '用户管理', 1, '/system/user', '/system/user/user', '', 'UserFilled', 1, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-31 11:26:43', 0);
INSERT INTO `sys_menu_1` VALUES (4, 2, '角色管理', 1, '/system/role', '/system/role/role', '', 'UserFilled', 2, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-31 11:26:55', 0);
INSERT INTO `sys_menu_1` VALUES (5, 2, '菜单管理', 1, '/system/permission', '/system/permission/permission', '', 'Menu', 3, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-31 11:27:15', 0);
INSERT INTO `sys_menu_1` VALUES (6, 3, '查看列表', 2, NULL, NULL, 'bnt.sysUser.list', NULL, 1, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-31 11:33:44', 0);
INSERT INTO `sys_menu_1` VALUES (7, 3, '添加', 2, NULL, NULL, 'bnt.sysUser.add', NULL, 1, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-26 15:09:18', 0);
INSERT INTO `sys_menu_1` VALUES (8, 3, '修改', 2, NULL, NULL, 'bnt.sysUser.update', NULL, 1, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-26 15:09:18', 0);
INSERT INTO `sys_menu_1` VALUES (9, 3, '删除', 2, NULL, NULL, 'bnt.sysUser.remove', NULL, 1, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-26 15:09:19', 0);
INSERT INTO `sys_menu_1` VALUES (10, 4, '查看列表', 2, NULL, NULL, 'bnt.sysRole.list', NULL, 1, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-31 11:34:23', 0);
INSERT INTO `sys_menu_1` VALUES (11, 4, '添加', 2, NULL, NULL, 'bnt.sysRole.add', NULL, 1, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-26 15:09:20', 0);
INSERT INTO `sys_menu_1` VALUES (12, 4, '修改', 2, NULL, NULL, 'bnt.sysRole.update', NULL, 1, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-26 15:09:21', 0);
INSERT INTO `sys_menu_1` VALUES (13, 4, '删除', 2, NULL, NULL, 'bnt.sysRole.remove', NULL, 1, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-26 15:09:21', 0);
INSERT INTO `sys_menu_1` VALUES (14, 5, '查看列表', 2, NULL, NULL, 'bnt.sysMenu.list', NULL, 1, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-31 11:34:37', 0);
INSERT INTO `sys_menu_1` VALUES (15, 5, '添加', 2, NULL, NULL, 'bnt.sysMenu.add', NULL, 1, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-26 15:09:22', 0);
INSERT INTO `sys_menu_1` VALUES (16, 5, '修改', 2, NULL, NULL, 'bnt.sysMenu.update', NULL, 1, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-26 15:09:22', 0);
INSERT INTO `sys_menu_1` VALUES (17, 5, '删除', 2, NULL, NULL, 'bnt.sysMenu.remove', NULL, 1, NULL, 0, 1, '2021-05-31 18:05:37', '2023-05-26 15:09:23', 0);
INSERT INTO `sys_menu_1` VALUES (18, 3, '分配角色', 2, NULL, NULL, 'bnt.sysUser.assignRole', NULL, 1, NULL, 0, 1, '2022-05-23 17:14:32', '2023-05-31 17:05:15', 1);
INSERT INTO `sys_menu_1` VALUES (19, 4, '分配权限', 2, 'assignAuth', 'system/sysRole/assignAuth', 'bnt.sysRole.assignAuth', NULL, 1, NULL, 1, 1, '2022-05-23 17:18:14', '2023-05-31 16:15:36', 1);
INSERT INTO `sys_menu_1` VALUES (20, 2, '部门管理', 1, '/system/department', '/system/department/department', '', 'Menu', 4, NULL, 0, 1, '2022-05-24 10:07:05', '2023-05-31 11:27:52', 0);
INSERT INTO `sys_menu_1` VALUES (21, 20, '查看列表', 2, NULL, NULL, 'bnt.sysDept.list', NULL, 1, NULL, 0, 1, '2022-05-24 10:07:44', '2023-05-31 11:34:47', 0);
INSERT INTO `sys_menu_1` VALUES (22, 2, '岗位管理', 1, '/system/post', '/system/post/post', '', 'Menu', 5, NULL, 0, 1, '2022-05-24 10:25:30', '2023-05-31 11:28:07', 0);
INSERT INTO `sys_menu_1` VALUES (23, 22, '查看列表', 2, NULL, NULL, 'bnt.sysPost.list', NULL, 1, NULL, 0, 1, '2022-05-24 10:25:45', '2023-05-31 11:35:00', 0);
INSERT INTO `sys_menu_1` VALUES (24, 20, '添加', 2, NULL, NULL, 'bnt.sysDept.add', NULL, 1, NULL, 0, 1, '2022-05-25 15:31:27', '2023-05-26 15:09:26', 0);
INSERT INTO `sys_menu_1` VALUES (25, 20, '修改', 2, NULL, NULL, 'bnt.sysDept.update', NULL, 1, NULL, 0, 1, '2022-05-25 15:31:41', '2023-05-26 15:09:26', 0);
INSERT INTO `sys_menu_1` VALUES (26, 20, '删除', 2, NULL, NULL, 'bnt.sysDept.remove', NULL, 1, NULL, 0, 1, '2022-05-25 15:31:59', '2023-05-26 15:09:27', 0);
INSERT INTO `sys_menu_1` VALUES (27, 22, '添加', 2, NULL, NULL, 'bnt.sysPost.add', NULL, 1, NULL, 0, 1, '2022-05-25 15:32:44', '2023-05-26 15:09:27', 0);
INSERT INTO `sys_menu_1` VALUES (28, 22, '修改', 2, NULL, NULL, 'bnt.sysPost.update', NULL, 1, NULL, 0, 1, '2022-05-25 15:32:58', '2023-05-26 15:09:27', 0);
INSERT INTO `sys_menu_1` VALUES (29, 22, '删除', 2, NULL, NULL, 'bnt.sysPost.remove', NULL, 1, NULL, 0, 1, '2022-05-25 15:33:11', '2023-05-26 15:09:28', 0);
INSERT INTO `sys_menu_1` VALUES (30, 34, '操作日志', 1, '/system/log/operationLog', '/system/log/operationLog/operationLog', '', 'DocumentRemove', 7, NULL, 0, 1, '2022-05-26 16:09:59', '2023-05-31 11:28:52', 0);
INSERT INTO `sys_menu_1` VALUES (31, 30, '查看列表', 2, NULL, NULL, 'bnt.sysOperLog.list', NULL, 1, NULL, 0, 1, '2022-05-26 16:10:17', '2023-05-31 11:35:13', 0);
INSERT INTO `sys_menu_1` VALUES (32, 34, '登录日志', 1, '/system/log/loginLog', '/system/log/loginLog/loginLog', '', 'DocumentRemove', 8, NULL, 0, 1, '2022-05-26 16:36:13', '2023-05-31 11:29:03', 0);
INSERT INTO `sys_menu_1` VALUES (33, 32, '查看列表', 2, NULL, NULL, 'bnt.sysLoginLog.list', NULL, 1, NULL, 0, 1, '2022-05-26 16:36:31', '2023-05-31 11:35:21', 0);
INSERT INTO `sys_menu_1` VALUES (34, 2, '日志管理', 0, '/system/log', '/system/log/operationLog', '', 'Document', 6, NULL, 0, 1, '2022-05-31 13:23:07', '2023-05-31 11:28:35', 0);
INSERT INTO `sys_menu_1` VALUES (36, 2, '测试', 2, NULL, NULL, 'ces', NULL, 1, NULL, 0, 1, '2023-05-26 17:27:53', '2023-05-26 17:41:40', 1);
INSERT INTO `sys_menu_1` VALUES (37, 2, '测试', 2, NULL, NULL, 'ces', NULL, 1, NULL, 0, 1, '2023-05-26 17:30:40', '2023-05-26 17:42:06', 1);
INSERT INTO `sys_menu_1` VALUES (38, 2, 'bnt.sysUser.list', 2, NULL, NULL, 'bnt.sysUser.list', NULL, 1, NULL, 0, 1, '2023-05-26 17:32:30', '2023-05-26 17:42:11', 1);
INSERT INTO `sys_menu_1` VALUES (39, 4, 'ces', 0, NULL, 'ces1', NULL, NULL, 1, NULL, 0, 1, '2023-05-26 17:33:36', '2023-05-31 08:56:51', 1);
INSERT INTO `sys_menu_1` VALUES (40, 0, 'ces', 0, 'ce', 'ce', NULL, 'Aim', 1, 'ce', 0, 1, '2023-05-26 17:41:53', '2023-05-31 08:44:32', 1);
INSERT INTO `sys_menu_1` VALUES (41, 3, '分配角色', 2, NULL, NULL, 'bnt.sysUser.assignRole', NULL, 1, NULL, 0, 1, '2023-05-31 11:38:14', '2023-05-31 17:04:06', 0);
INSERT INTO `sys_menu_1` VALUES (42, 4, '分配权限', 2, NULL, NULL, 'bnt.sysRole.assignAuth', NULL, 1, NULL, 0, 1, '2023-05-31 11:40:30', '2023-05-31 16:16:00', 0);
INSERT INTO `sys_menu_1` VALUES (43, 4, '测试', 2, NULL, NULL, '测试', NULL, 1, NULL, 0, 1, '2023-05-31 11:43:59', '2023-05-31 11:44:42', 1);
INSERT INTO `sys_menu_1` VALUES (44, 4, '分配测试', 2, NULL, NULL, 'bnt.sysRole.demo', NULL, 1, NULL, 0, 1, '2023-05-31 11:45:01', '2023-05-31 11:45:11', 1);
INSERT INTO `sys_menu_1` VALUES (45, 0, '专辑管理', 0, '/album/albumList', NULL, NULL, 'Film', 1, NULL, 0, 1, '2023-05-31 13:59:44', '2023-05-31 13:59:44', 0);
INSERT INTO `sys_menu_1` VALUES (46, 45, '专辑列表', 1, '/album/albumList', '/album/albumList/albumList', NULL, 'List', 1, NULL, 0, 1, '2023-05-31 14:01:32', '2023-05-31 14:01:32', 0);
INSERT INTO `sys_menu_1` VALUES (47, 46, '专辑详情', 2, '/album/showAlbumDetails', '/album/albumList/showAlbumDetails', 'bnt.album.viewDetail', 'Document', 1, '/album/albumList', 1, 1, '2023-05-31 14:03:35', '2023-05-31 14:23:53', 0);
INSERT INTO `sys_menu_1` VALUES (48, 46, '查看专辑详情', 2, NULL, NULL, 'bnt.sysUser.viewDetail', NULL, 1, NULL, 0, 1, '2023-05-31 14:13:22', '2023-05-31 14:25:01', 1);
INSERT INTO `sys_menu_1` VALUES (49, 46, '通过/不通过', 2, NULL, NULL, 'bnt.album.passAndNotPass', NULL, 1, NULL, 0, 1, '2023-05-31 14:26:10', '2023-05-31 14:26:10', 0);
INSERT INTO `sys_menu_1` VALUES (50, 0, '订单管理', 0, '/order/orderList', '', NULL, 'DocumentCopy', 1, NULL, 0, 1, '2023-05-31 14:27:33', '2023-05-31 14:46:50', 0);
INSERT INTO `sys_menu_1` VALUES (51, 50, '订单列表', 0, '/order/orderList', '/order/orderList/orderList', NULL, 'List', 1, NULL, 0, 1, '2023-05-31 14:43:50', '2023-05-31 18:18:32', 0);
INSERT INTO `sys_menu_1` VALUES (52, 51, '订单详情', 2, '/order/showOrderDetails', '/order/orderList/showOrderDetails', 'bnt.order.viewOrderDetail', NULL, 1, NULL, 1, 1, '2023-05-31 14:45:04', '2023-05-31 14:45:04', 0);
INSERT INTO `sys_menu_1` VALUES (53, 0, '会员管理', 0, '/member/memberList', '', NULL, 'UserFilled', 1, NULL, 0, 1, '2023-05-31 14:46:13', '2023-05-31 14:58:18', 0);
INSERT INTO `sys_menu_1` VALUES (54, 53, '会员列表', 1, '/member/memberList', '/member/memberList/memberList', NULL, 'UserFilled', 1, NULL, 0, 1, '2023-05-31 14:47:31', '2023-05-31 14:47:31', 0);
INSERT INTO `sys_menu_1` VALUES (55, 45, '声音管理', 0, '/album/trackList', '/album/trackList/trackList', NULL, 'Headset', 1, NULL, 0, 1, '2023-05-31 14:53:48', '2023-05-31 14:57:43', 0);
INSERT INTO `sys_menu_1` VALUES (56, 55, '声音列表', 1, '/album/trackList', '/album/trackList/trackList', NULL, 'Headset', 1, NULL, 0, 1, '2023-05-31 14:54:16', '2023-05-31 14:54:16', 0);
INSERT INTO `sys_menu_1` VALUES (57, 55, '声音详情', 2, '/album/showTrackDetails', '/album/trackList/showTrackDetails', 'bnt.track.viewTrackDetail', NULL, 1, '/album/trackList', 1, 1, '2023-05-31 14:55:53', '2023-05-31 19:14:51', 1);
INSERT INTO `sys_menu_1` VALUES (58, 45, '分类管理', 1, '/album/category', '/album/category/category', NULL, 'Menu', 1, NULL, 0, 1, '2023-05-31 14:59:23', '2023-05-31 14:59:55', 0);
INSERT INTO `sys_menu_1` VALUES (59, 45, '分类属性管理', 1, '/album/categoryAttribute', '/album/categoryAttribute/categoryAttribute', NULL, 'Grid', 1, NULL, 0, 1, '2023-05-31 15:00:27', '2023-05-31 15:00:27', 0);
INSERT INTO `sys_menu_1` VALUES (60, 51, 'ces', 2, NULL, NULL, 'ces', NULL, 1, NULL, 0, 1, '2023-05-31 18:15:44', '2023-05-31 18:39:38', 1);
INSERT INTO `sys_menu_1` VALUES (61, 56, '通过/不通过', 2, NULL, '', 'bnt.track.passAndNotPass', NULL, 1, '', 0, 1, '2023-05-31 19:13:21', '2023-05-31 19:13:52', 0);
INSERT INTO `sys_menu_1` VALUES (62, 56, '声音详情', 2, '/album/showTrackDetails', '/album/trackList/showTrackDetails', 'bnt.track.viewTrackDetail', NULL, 1, '/album/trackList', 1, 1, '2023-05-31 19:14:42', '2023-05-31 19:14:42', 0);

-- ----------------------------
-- Table structure for sys_oper_log
-- ----------------------------
DROP TABLE IF EXISTS `sys_oper_log`;
CREATE TABLE `sys_oper_log`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '日志主键',
  `title` varchar(50) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci NULL DEFAULT '' COMMENT '模块标题',
  `business_type` varchar(20) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci NULL DEFAULT '0' COMMENT '业务类型（0其它 1新增 2修改 3删除）',
  `method` varchar(100) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci NULL DEFAULT '' COMMENT '方法名称',
  `request_method` varchar(10) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci NULL DEFAULT '' COMMENT '请求方式',
  `operator_type` varchar(20) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci NULL DEFAULT '0' COMMENT '操作类别（0其它 1后台用户 2手机端用户）',
  `oper_name` varchar(50) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci NULL DEFAULT '' COMMENT '操作人员',
  `dept_name` varchar(50) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci NULL DEFAULT '' COMMENT '部门名称',
  `oper_url` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci NULL DEFAULT '' COMMENT '请求URL',
  `oper_ip` varchar(128) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci NULL DEFAULT '' COMMENT '主机地址',
  `oper_param` varchar(2000) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci NULL DEFAULT '' COMMENT '请求参数',
  `json_result` varchar(2000) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci NULL DEFAULT '' COMMENT '返回参数',
  `status` int NULL DEFAULT 0 COMMENT '操作状态（0正常 1异常）',
  `error_msg` varchar(2000) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci NULL DEFAULT '' COMMENT '错误消息',
  `oper_time` datetime NULL DEFAULT NULL COMMENT '操作时间',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `update_time` timestamp NULL DEFAULT NULL ON UPDATE CURRENT_TIMESTAMP,
  `is_deleted` tinyint NOT NULL DEFAULT 0 COMMENT '删除标记（0:不可用 1:可用）',
  PRIMARY KEY (`id`) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 267 CHARACTER SET = utf8mb3 COLLATE = utf8mb3_general_ci COMMENT = '操作日志记录' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of sys_oper_log
-- ----------------------------
INSERT INTO `sys_oper_log` VALUES (1, '角色管理', '1', 'com.atguigu.auth.controller.SysRoleController.save()', 'POST', '1', 'admin', '', '/admin/auth/sysRole/save', '', '{\"param\":{},\"roleCode\":\"\",\"roleName\":\"test\",\"id\":5}', '{\"code\":200,\"message\":\"成功\"}', 0, '', NULL, '2022-05-26 15:59:44', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (2, '角色管理', 'DELETE', 'com.atguigu.auth.controller.SysRoleController.remove()', 'DELETE', 'MANAGE', 'admin', '', '/admin/auth/sysRole/remove/5', '', '', '{\"code\":200,\"message\":\"成功\"}', 0, '', NULL, '2022-05-26 16:05:27', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (3, '角色管理', 'DELETE', 'com.atguigu.auth.controller.SysRoleController.remove()', 'DELETE', 'MANAGE', 'admin', '', '/admin/auth/sysRole/remove/4', '127.0.0.1', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-26 16:52:40', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (4, '角色管理', 'UPDATE', 'com.atguigu.auth.controller.SysRoleController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/auth/sysRole/update', '127.0.0.1', '{\"isDeleted\":0,\"createTime\":1622507920000,\"param\":{},\"roleCode\":\"\",\"roleName\":\"普通管理员\",\"description\":\"普通管理员\",\"updateTime\":1645670566000,\"id\":2}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-27 08:47:54', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (5, '菜单管理', 'UPDATE', 'com.atguigu.auth.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/auth/sysMenu/update', '127.0.0.1', '{\"code\":\"SysRole\",\"select\":false,\"level\":3,\"updateTime\":1653287810000,\"type\":1,\"parentId\":2,\"isDeleted\":0,\"children\":[{\"code\":\"btn.SysRole.list\",\"select\":false,\"level\":4,\"updateTime\":1622460772000,\"type\":2,\"parentId\":4,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"查看\",\"id\":10},{\"code\":\"btn.SysRole.add\",\"select\":false,\"level\":4,\"updateTime\":1653547976000,\"type\":2,\"parentId\":4,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"添加\",\"id\":11},{\"code\":\"btn.SysRole.update\",\"select\":false,\"level\":4,\"updateTime\":1653547981000,\"type\":2,\"parentId\":4,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"修改\",\"id\":12},{\"code\":\"btn.SysRole.remove\",\"select\":false,\"level\":4,\"updateTime\":1622507874000,\"type\":2,\"parentId\":4,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"删除\",\"id\":13},{\"code\":\"btn.SysRole.assignAuth\",\"select\":false,\"level\":4,\"toCode\":\"AssignAuth\",\"updateTime\":1653376735000,\"type\":2,\"parentId\":4,\"isDeleted\":0,\"children\":[],\"createTime\":1653297494000,\"param\":{},\"name\":\"分配权限\",\"id\":19}],\"createTime\":1622455537000,\"param\":{},\"name\":\"角色管理\",\"id\":4}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-27 08:48:08', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (6, '岗位管理', 'UPDATE', 'com.atguigu.auth.controller.SysPostController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/auth/sysPost/update', '127.0.0.1', '{\"isDeleted\":0,\"createTime\":1653359648000,\"param\":{},\"name\":\"总经理\",\"description\":\"2\",\"postCode\":\"zjl\",\"id\":6,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-27 08:56:29', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (7, '岗位管理', 'INSERT', 'com.atguigu.auth.controller.SysPostController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/auth/sysPost/save', '127.0.0.1', '{\"param\":{},\"name\":\"网咨\",\"description\":\"\",\"postCode\":\"wz\",\"id\":7,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-27 08:56:37', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (8, '岗位管理', 'DELETE', 'com.atguigu.auth.controller.SysPostController.remove()', 'DELETE', 'MANAGE', 'admin', '', '/admin/auth/sysPost/remove/7', '127.0.0.1', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-27 08:56:41', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (9, '菜单管理', 'UPDATE', 'com.atguigu.auth.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/auth/sysMenu/update', '127.0.0.1', '{\"code\":\"btn.sysDept.list\",\"select\":false,\"level\":4,\"toCode\":\"\",\"updateTime\":1653358064000,\"type\":2,\"parentId\":20,\"isDeleted\":0,\"children\":[],\"createTime\":1653358064000,\"param\":{},\"name\":\"查看\",\"id\":21}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-27 09:02:49', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (10, '菜单管理', 'UPDATE', 'com.atguigu.auth.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/auth/sysMenu/update', '127.0.0.1', '{\"code\":\"btn.sysDept.add\",\"select\":false,\"level\":4,\"toCode\":\"\",\"updateTime\":1653463887000,\"type\":2,\"parentId\":20,\"isDeleted\":0,\"children\":[],\"createTime\":1653463887000,\"param\":{},\"name\":\"添加\",\"id\":24}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-27 09:02:55', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (11, '菜单管理', 'UPDATE', 'com.atguigu.auth.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/auth/sysMenu/update', '127.0.0.1', '{\"code\":\"btn.sysDept.update\",\"select\":false,\"level\":4,\"toCode\":\"\",\"updateTime\":1653463901000,\"type\":2,\"parentId\":20,\"isDeleted\":0,\"children\":[],\"createTime\":1653463901000,\"param\":{},\"name\":\"修改\",\"id\":25}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-27 09:03:01', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (12, '菜单管理', 'UPDATE', 'com.atguigu.auth.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/auth/sysMenu/update', '127.0.0.1', '{\"code\":\"btn.sysDept.remove\",\"select\":false,\"level\":4,\"toCode\":\"\",\"updateTime\":1653463919000,\"type\":2,\"parentId\":20,\"isDeleted\":0,\"children\":[],\"createTime\":1653463919000,\"param\":{},\"name\":\"删除\",\"id\":26}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-27 09:03:07', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (13, '部门管理', 'UPDATE', 'com.atguigu.auth.controller.SysDeptController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/auth/sysDept/update', '127.0.0.1', '{\"leader\":\"张老师\",\"updateTime\":1653447072000,\"parentId\":2012,\"sortValue\":1,\"isDeleted\":0,\"createTime\":1653447072000,\"param\":{},\"phone\":\"15090909909\",\"name\":\"Java学科\",\"id\":2016,\"treePath\":\",1,20,2012,2012,\",\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-27 09:11:28', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (14, '部门管理', 'INSERT', 'com.atguigu.auth.controller.SysDeptController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/auth/sysDept/save', '127.0.0.1', '{\"leader\":\"李老师\",\"parentId\":2012,\"param\":{},\"phone\":\"15090980989\",\"name\":\"大数据学科\",\"id\":2017,\"treePath\":\",1,20,2012,2012,\"}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-27 09:11:54', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (15, '部门管理', 'UPDATE', 'com.atguigu.auth.controller.SysDeptController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/auth/sysDept/update', '127.0.0.1', '{\"leader\":\"李老师\",\"parentId\":2012,\"sortValue\":1,\"isDeleted\":0,\"createTime\":1653613914000,\"param\":{},\"phone\":\"15090980989\",\"name\":\"大数据学科\",\"id\":2017,\"treePath\":\",1,20,2012,2012,\",\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-27 09:16:38', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (16, '角色管理', 'UPDATE', 'com.atguigu.auth.controller.SysRoleController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/auth/sysRole/update', '127.0.0.1', '{\"isDeleted\":0,\"createTime\":1622507920000,\"param\":{},\"roleCode\":\"COMMON\",\"roleName\":\"普通管理员\",\"description\":\"普通管理员\",\"updateTime\":1645670566000,\"id\":2}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-27 09:28:15', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (17, '角色管理', 'INSERT', 'com.atguigu.auth.controller.SysRoleController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/auth/sysRole/save', '127.0.0.1', '{\"param\":{},\"roleCode\":\"\",\"roleName\":\"用户管理员\",\"id\":6}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-27 10:42:18', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (18, '角色管理', 'UPDATE', 'com.atguigu.auth.controller.SysRoleController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/auth/sysRole/update', '127.0.0.1', '{\"isDeleted\":0,\"createTime\":1653619337000,\"param\":{},\"roleCode\":\"\",\"roleName\":\"用户管理员\",\"updateTime\":1653619337000,\"id\":6}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-27 10:43:59', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (19, '菜单管理', 'UPDATE', 'com.atguigu.auth.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/auth/sysMenu/update', '127.0.0.1', '{\"code\":\"sysUser\",\"select\":false,\"level\":3,\"updateTime\":1653957062000,\"type\":1,\"parentId\":2,\"path\":\"sysUser/list\",\"sortValue\":1,\"component\":\"auth/sysUser/list\",\"isDeleted\":0,\"children\":[{\"code\":\"bnt.sysUser.list\",\"select\":false,\"level\":4,\"updateTime\":1653957062000,\"type\":2,\"parentId\":3,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"查看\",\"id\":6,\"status\":1},{\"code\":\"bnt.sysUser.add\",\"select\":false,\"level\":4,\"updateTime\":1653957062000,\"type\":2,\"parentId\":3,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"添加\",\"id\":7,\"status\":1},{\"code\":\"bnt.sysUser.update\",\"select\":false,\"level\":4,\"updateTime\":1653957062000,\"type\":2,\"parentId\":3,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"修改\",\"id\":8,\"status\":1},{\"code\":\"bnt.sysUser.remove\",\"select\":false,\"level\":4,\"updateTime\":1653957062000,\"type\":2,\"parentId\":3,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"删除\",\"id\":9,\"status\":1},{\"code\":\"bnt.sysUser.assignRole\",\"select\":false,\"level\":4,\"toCode\":\"\",\"updateTime\":1653957062000,\"type\":2,\"parentId\":3,\"isDeleted\":0,\"children\":[],\"createTime\":1653297272000,\"param\":{},\"name\":\"分配角色\",\"id\":18,\"status\":1}],\"createTime\":1622455537000,\"param\":{},\"name\":\"用户管理\",\"perms\":\"bnt.sysUser.list\",\"id\":3,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-31 09:14:26', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (20, '菜单管理', 'UPDATE', 'com.atguigu.auth.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/auth/sysMenu/update', '127.0.0.1', '{\"code\":\"sysRole\",\"select\":false,\"level\":3,\"updateTime\":1653957062000,\"type\":1,\"parentId\":2,\"path\":\"sysRole/list\",\"sortValue\":0,\"component\":\"auth/sysRole/list\",\"isDeleted\":0,\"children\":[{\"code\":\"bnt.sysRole.list\",\"select\":false,\"level\":4,\"updateTime\":1653959708000,\"type\":2,\"parentId\":4,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysRole.list\",\"id\":10,\"status\":1},{\"code\":\"bnt.sysRole.add\",\"select\":false,\"level\":4,\"updateTime\":1653959708000,\"type\":2,\"parentId\":4,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.sysRole.add\",\"id\":11,\"status\":1},{\"code\":\"bnt.sysRole.update\",\"select\":false,\"level\":4,\"updateTime\":1653959708000,\"type\":2,\"parentId\":4,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"修改\",\"perms\":\"bnt.sysRole.update\",\"id\":12,\"status\":1},{\"code\":\"bnt.sysRole.remove\",\"select\":false,\"level\":4,\"updateTime\":1653959708000,\"type\":2,\"parentId\":4,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"删除\",\"perms\":\"bnt.sysRole.remove\",\"id\":13,\"status\":1},{\"code\":\"bnt.sysRole.assignAuth\",\"select\":false,\"level\":4,\"toCode\":\"assignAuth\",\"updateTime\":1653959708000,\"type\":2,\"parentId\":4,\"isDeleted\":0,\"children\":[],\"createTime\":1653297494000,\"param\":{},\"name\":\"分配权限\",\"perms\":\"bnt.sysRole.assignAuth\",\"id\":19,\"status\":1}],\"createTime\":1622455537000,\"param\":{},\"name\":\"角色管理\",\"perms\":\" bnt.sysRole.list\",\"id\":4,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-31 09:18:12', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (21, '菜单管理', 'UPDATE', 'com.atguigu.auth.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/auth/sysMenu/update', '127.0.0.1', '{\"code\":\"sysMenu\",\"select\":false,\"level\":3,\"updateTime\":1653957062000,\"type\":1,\"parentId\":2,\"path\":\"sysMenu/list\",\"sortValue\":0,\"component\":\"auth/sysMenu/list\",\"isDeleted\":0,\"children\":[{\"code\":\"bnt.sysMenu.list\",\"select\":false,\"level\":4,\"updateTime\":1653959708000,\"type\":2,\"parentId\":5,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysMenu.list\",\"id\":14,\"status\":1},{\"code\":\"bnt.sysMenu.add\",\"select\":false,\"level\":4,\"updateTime\":1653959708000,\"type\":2,\"parentId\":5,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.sysMenu.add\",\"id\":15,\"status\":1},{\"code\":\"bnt.sysMenu.update\",\"select\":false,\"level\":4,\"updateTime\":1653959708000,\"type\":2,\"parentId\":5,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"修改\",\"perms\":\"bnt.sysMenu.update\",\"id\":16,\"status\":1},{\"code\":\"bnt.sysMenu.remove\",\"select\":false,\"level\":4,\"updateTime\":1653959708000,\"type\":2,\"parentId\":5,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"删除\",\"perms\":\"bnt.sysMenu.remove\",\"id\":17,\"status\":1}],\"createTime\":1622455537000,\"param\":{},\"name\":\"菜单管理\",\"perms\":\"bnt.sysMenu.list\",\"id\":5,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-31 09:18:37', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (22, '菜单管理', 'UPDATE', 'com.atguigu.auth.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/auth/sysMenu/update', '127.0.0.1', '{\"code\":\"sysDept\",\"select\":false,\"level\":3,\"toCode\":\"\",\"updateTime\":1653957062000,\"type\":1,\"parentId\":2,\"path\":\"sysDept/list\",\"sortValue\":0,\"component\":\"auth/sysDept/list\",\"isDeleted\":0,\"children\":[{\"code\":\"bnt.sysDept.list\",\"select\":false,\"level\":4,\"toCode\":\"\",\"updateTime\":1653959708000,\"type\":2,\"parentId\":20,\"isDeleted\":0,\"children\":[],\"createTime\":1653358064000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysDept.list\",\"id\":21,\"status\":1},{\"code\":\"bnt.sysDept.add\",\"select\":false,\"level\":4,\"toCode\":\"\",\"updateTime\":1653959708000,\"type\":2,\"parentId\":20,\"isDeleted\":0,\"children\":[],\"createTime\":1653463887000,\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.sysDept.add\",\"id\":24,\"status\":1},{\"code\":\"bnt.sysDept.update\",\"select\":false,\"level\":4,\"toCode\":\"\",\"updateTime\":1653959708000,\"type\":2,\"parentId\":20,\"isDeleted\":0,\"children\":[],\"createTime\":1653463901000,\"param\":{},\"name\":\"修改\",\"perms\":\"bnt.sysDept.update\",\"id\":25,\"status\":1},{\"code\":\"bnt.sysDept.remove\",\"select\":false,\"level\":4,\"toCode\":\"\",\"updateTime\":1653959708000,\"type\":2,\"parentId\":20,\"isDeleted\":0,\"children\":[],\"createTime\":1653463919000,\"param\":{},\"name\":\"删除\",\"perms\":\"bnt.sysDept.remove\",\"id\":26,\"status\":1}],\"createTime\":1653358025000,\"param\":{},\"name\":\"部门管理\",\"perms\":\"bnt.sysDept.list\",\"id\":20,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-31 09:19:04', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (23, '菜单管理', 'UPDATE', 'com.atguigu.auth.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/auth/sysMenu/update', '127.0.0.1', '{\"code\":\"sysPost\",\"select\":false,\"level\":3,\"toCode\":\"\",\"updateTime\":1653957062000,\"type\":1,\"parentId\":2,\"path\":\"sysPost/list\",\"sortValue\":0,\"component\":\"auth/sysPost/list\",\"isDeleted\":0,\"children\":[{\"code\":\"bnt.sysPost.list\",\"select\":false,\"level\":4,\"toCode\":\"\",\"updateTime\":1653959708000,\"type\":2,\"parentId\":22,\"isDeleted\":0,\"children\":[],\"createTime\":1653359145000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysPost.list\",\"id\":23,\"status\":1},{\"code\":\"bnt.sysPost.add\",\"select\":false,\"level\":4,\"toCode\":\"\",\"updateTime\":1653959708000,\"type\":2,\"parentId\":22,\"isDeleted\":0,\"children\":[],\"createTime\":1653463964000,\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.sysPost.add\",\"id\":27,\"status\":1},{\"code\":\"bnt.sysPost.update\",\"select\":false,\"level\":4,\"toCode\":\"\",\"updateTime\":1653959708000,\"type\":2,\"parentId\":22,\"isDeleted\":0,\"children\":[],\"createTime\":1653463978000,\"param\":{},\"name\":\"修改\",\"perms\":\"bnt.sysPost.update\",\"id\":28,\"status\":1},{\"code\":\"bnt.sysPost.remove\",\"select\":false,\"level\":4,\"toCode\":\"\",\"updateTime\":1653959708000,\"type\":2,\"parentId\":22,\"isDeleted\":0,\"children\":[],\"createTime\":1653463991000,\"param\":{},\"name\":\"删除\",\"perms\":\"bnt.sysPost.remove\",\"id\":29,\"status\":1}],\"createTime\":1653359130000,\"param\":{},\"name\":\"岗位管理\",\"perms\":\"bnt.sysPost.list\",\"id\":22,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-31 09:19:23', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (24, '菜单管理', 'UPDATE', 'com.atguigu.auth.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/auth/sysMenu/update', '127.0.0.1', '{\"code\":\"sysOperLog\",\"select\":false,\"level\":3,\"toCode\":\"\",\"updateTime\":1653957062000,\"type\":1,\"parentId\":2,\"path\":\"sysOperLog/list\",\"sortValue\":0,\"component\":\"auth/sysOperLog/list\",\"isDeleted\":0,\"children\":[{\"code\":\"bnt.sysOperLog.list\",\"select\":false,\"level\":4,\"toCode\":\"\",\"updateTime\":1653959708000,\"type\":2,\"parentId\":30,\"isDeleted\":0,\"children\":[],\"createTime\":1653552617000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysOperLog.list\",\"id\":31,\"status\":1}],\"createTime\":1653552599000,\"param\":{},\"name\":\"操作日志\",\"perms\":\"bnt.sysOperLog.list\",\"id\":30,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-31 09:19:40', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (25, '菜单管理', 'UPDATE', 'com.atguigu.auth.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/auth/sysMenu/update', '127.0.0.1', '{\"code\":\"sysLoginLog\",\"select\":false,\"level\":3,\"toCode\":\"\",\"updateTime\":1653957062000,\"type\":1,\"parentId\":2,\"path\":\"sysLoginLog/list\",\"sortValue\":0,\"component\":\"auth/sysLoginLog/list\",\"isDeleted\":0,\"children\":[{\"code\":\"bnt.sysLoginLog.list\",\"select\":false,\"level\":4,\"toCode\":\"\",\"updateTime\":1653957062000,\"type\":1,\"parentId\":32,\"isDeleted\":0,\"children\":[],\"createTime\":1653554191000,\"param\":{},\"name\":\"查看\",\"id\":33,\"status\":1}],\"createTime\":1653554173000,\"param\":{},\"name\":\"登录日志\",\"perms\":\" bnt.sysLoginLog.list\",\"id\":32,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-31 09:20:09', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (26, '菜单管理', 'UPDATE', 'com.atguigu.auth.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/auth/sysMenu/update', '127.0.0.1', '{\"code\":\"sysUser\",\"select\":false,\"level\":2,\"updateTime\":1653957062000,\"type\":1,\"parentId\":2,\"path\":\"sysUser\",\"sortValue\":1,\"component\":\"auth/sysUser/list\",\"isDeleted\":0,\"children\":[{\"code\":\"bnt.sysUser.list\",\"select\":false,\"level\":3,\"updateTime\":1653959708000,\"type\":2,\"parentId\":3,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysUser.list\",\"id\":6,\"status\":1},{\"code\":\"bnt.sysUser.add\",\"select\":false,\"level\":3,\"updateTime\":1653959708000,\"type\":2,\"parentId\":3,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.sysUser.add\",\"id\":7,\"status\":1},{\"code\":\"bnt.sysUser.update\",\"select\":false,\"level\":3,\"updateTime\":1653959708000,\"type\":2,\"parentId\":3,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"修改\",\"perms\":\"bnt.sysUser.update\",\"id\":8,\"status\":1},{\"code\":\"bnt.sysUser.remove\",\"select\":false,\"level\":3,\"updateTime\":1653959708000,\"type\":2,\"parentId\":3,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"删除\",\"perms\":\"bnt.sysUser.remove\",\"id\":9,\"status\":1},{\"code\":\"bnt.sysUser.assignRole\",\"select\":false,\"level\":3,\"toCode\":\"\",\"updateTime\":1653959708000,\"type\":2,\"parentId\":3,\"isDeleted\":0,\"children\":[],\"createTime\":1653297272000,\"param\":{},\"name\":\"分配角色\",\"perms\":\"bnt.sysUser.assignRole\",\"id\":18,\"status\":1}],\"createTime\":1622455537000,\"param\":{},\"name\":\"用户管理\",\"perms\":\"bnt.sysUser.list\",\"id\":3,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-31 09:41:35', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (27, '菜单管理', 'UPDATE', 'com.atguigu.auth.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/auth/sysMenu/update', '127.0.0.1', '{\"code\":\"sysRole\",\"select\":false,\"level\":2,\"updateTime\":1653957062000,\"type\":1,\"parentId\":2,\"path\":\"sysRole\",\"sortValue\":0,\"component\":\"auth/sysRole/list\",\"isDeleted\":0,\"children\":[{\"code\":\"bnt.sysRole.list\",\"select\":false,\"level\":3,\"updateTime\":1653959708000,\"type\":2,\"parentId\":4,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysRole.list\",\"id\":10,\"status\":1},{\"code\":\"bnt.sysRole.add\",\"select\":false,\"level\":3,\"updateTime\":1653959708000,\"type\":2,\"parentId\":4,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.sysRole.add\",\"id\":11,\"status\":1},{\"code\":\"bnt.sysRole.update\",\"select\":false,\"level\":3,\"updateTime\":1653959708000,\"type\":2,\"parentId\":4,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"修改\",\"perms\":\"bnt.sysRole.update\",\"id\":12,\"status\":1},{\"code\":\"bnt.sysRole.remove\",\"select\":false,\"level\":3,\"updateTime\":1653959708000,\"type\":2,\"parentId\":4,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"删除\",\"perms\":\"bnt.sysRole.remove\",\"id\":13,\"status\":1},{\"code\":\"bnt.sysRole.assignAuth\",\"select\":false,\"level\":3,\"toCode\":\"assignAuth\",\"updateTime\":1653959708000,\"type\":2,\"parentId\":4,\"isDeleted\":0,\"children\":[],\"createTime\":1653297494000,\"param\":{},\"name\":\"分配权限\",\"perms\":\"bnt.sysRole.assignAuth\",\"id\":19,\"status\":1}],\"createTime\":1622455537000,\"param\":{},\"name\":\"角色管理\",\"perms\":\" bnt.sysRole.list\",\"id\":4,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-31 09:41:42', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (28, '菜单管理', 'UPDATE', 'com.atguigu.auth.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/auth/sysMenu/update', '127.0.0.1', '{\"code\":\"sysMenu\",\"select\":false,\"level\":2,\"updateTime\":1653957062000,\"type\":1,\"parentId\":2,\"path\":\"sysMenu\",\"sortValue\":0,\"component\":\"auth/sysMenu/list\",\"isDeleted\":0,\"children\":[{\"code\":\"bnt.sysMenu.list\",\"select\":false,\"level\":3,\"updateTime\":1653959708000,\"type\":2,\"parentId\":5,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysMenu.list\",\"id\":14,\"status\":1},{\"code\":\"bnt.sysMenu.add\",\"select\":false,\"level\":3,\"updateTime\":1653959708000,\"type\":2,\"parentId\":5,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.sysMenu.add\",\"id\":15,\"status\":1},{\"code\":\"bnt.sysMenu.update\",\"select\":false,\"level\":3,\"updateTime\":1653959708000,\"type\":2,\"parentId\":5,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"修改\",\"perms\":\"bnt.sysMenu.update\",\"id\":16,\"status\":1},{\"code\":\"bnt.sysMenu.remove\",\"select\":false,\"level\":3,\"updateTime\":1653959708000,\"type\":2,\"parentId\":5,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"删除\",\"perms\":\"bnt.sysMenu.remove\",\"id\":17,\"status\":1}],\"createTime\":1622455537000,\"param\":{},\"name\":\"菜单管理\",\"perms\":\"bnt.sysMenu.list\",\"id\":5,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-31 09:41:51', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (29, '菜单管理', 'UPDATE', 'com.atguigu.auth.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/auth/sysMenu/update', '127.0.0.1', '{\"code\":\"sysDept\",\"select\":false,\"level\":2,\"toCode\":\"\",\"updateTime\":1653957062000,\"type\":1,\"parentId\":2,\"path\":\"sysDept\",\"sortValue\":0,\"component\":\"auth/sysDept/list\",\"isDeleted\":0,\"children\":[{\"code\":\"bnt.sysDept.list\",\"select\":false,\"level\":3,\"toCode\":\"\",\"updateTime\":1653959708000,\"type\":2,\"parentId\":20,\"isDeleted\":0,\"children\":[],\"createTime\":1653358064000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysDept.list\",\"id\":21,\"status\":1},{\"code\":\"bnt.sysDept.add\",\"select\":false,\"level\":3,\"toCode\":\"\",\"updateTime\":1653959708000,\"type\":2,\"parentId\":20,\"isDeleted\":0,\"children\":[],\"createTime\":1653463887000,\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.sysDept.add\",\"id\":24,\"status\":1},{\"code\":\"bnt.sysDept.update\",\"select\":false,\"level\":3,\"toCode\":\"\",\"updateTime\":1653959708000,\"type\":2,\"parentId\":20,\"isDeleted\":0,\"children\":[],\"createTime\":1653463901000,\"param\":{},\"name\":\"修改\",\"perms\":\"bnt.sysDept.update\",\"id\":25,\"status\":1},{\"code\":\"bnt.sysDept.remove\",\"select\":false,\"level\":3,\"toCode\":\"\",\"updateTime\":1653959708000,\"type\":2,\"parentId\":20,\"isDeleted\":0,\"children\":[],\"createTime\":1653463919000,\"param\":{},\"name\":\"删除\",\"perms\":\"bnt.sysDept.remove\",\"id\":26,\"status\":1}],\"createTime\":1653358025000,\"param\":{},\"name\":\"部门管理\",\"perms\":\"bnt.sysDept.list\",\"id\":20,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-31 09:41:58', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (30, '菜单管理', 'UPDATE', 'com.atguigu.auth.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/auth/sysMenu/update', '127.0.0.1', '{\"code\":\"sysPost\",\"select\":false,\"level\":2,\"toCode\":\"\",\"updateTime\":1653957062000,\"type\":1,\"parentId\":2,\"path\":\"sysPost\",\"sortValue\":0,\"component\":\"auth/sysPost/list\",\"isDeleted\":0,\"children\":[{\"code\":\"bnt.sysPost.list\",\"select\":false,\"level\":3,\"toCode\":\"\",\"updateTime\":1653959708000,\"type\":2,\"parentId\":22,\"isDeleted\":0,\"children\":[],\"createTime\":1653359145000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysPost.list\",\"id\":23,\"status\":1},{\"code\":\"bnt.sysPost.add\",\"select\":false,\"level\":3,\"toCode\":\"\",\"updateTime\":1653959708000,\"type\":2,\"parentId\":22,\"isDeleted\":0,\"children\":[],\"createTime\":1653463964000,\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.sysPost.add\",\"id\":27,\"status\":1},{\"code\":\"bnt.sysPost.update\",\"select\":false,\"level\":3,\"toCode\":\"\",\"updateTime\":1653959708000,\"type\":2,\"parentId\":22,\"isDeleted\":0,\"children\":[],\"createTime\":1653463978000,\"param\":{},\"name\":\"修改\",\"perms\":\"bnt.sysPost.update\",\"id\":28,\"status\":1},{\"code\":\"bnt.sysPost.remove\",\"select\":false,\"level\":3,\"toCode\":\"\",\"updateTime\":1653959708000,\"type\":2,\"parentId\":22,\"isDeleted\":0,\"children\":[],\"createTime\":1653463991000,\"param\":{},\"name\":\"删除\",\"perms\":\"bnt.sysPost.remove\",\"id\":29,\"status\":1}],\"createTime\":1653359130000,\"param\":{},\"name\":\"岗位管理\",\"perms\":\"bnt.sysPost.list\",\"id\":22,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-31 09:42:04', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (31, '菜单管理', 'UPDATE', 'com.atguigu.auth.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/auth/sysMenu/update', '127.0.0.1', '{\"code\":\"sysOperLog\",\"select\":false,\"level\":2,\"toCode\":\"\",\"updateTime\":1653957062000,\"type\":1,\"parentId\":2,\"path\":\"sysOperLog\",\"sortValue\":0,\"component\":\"auth/sysOperLog/list\",\"isDeleted\":0,\"children\":[{\"code\":\"bnt.sysOperLog.list\",\"select\":false,\"level\":3,\"toCode\":\"\",\"updateTime\":1653959708000,\"type\":2,\"parentId\":30,\"isDeleted\":0,\"children\":[],\"createTime\":1653552617000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysOperLog.list\",\"id\":31,\"status\":1}],\"createTime\":1653552599000,\"param\":{},\"name\":\"操作日志\",\"perms\":\"bnt.sysOperLog.list\",\"id\":30,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-31 09:42:09', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (32, '菜单管理', 'UPDATE', 'com.atguigu.auth.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/auth/sysMenu/update', '127.0.0.1', '{\"code\":\"sysLoginLog\",\"select\":false,\"level\":2,\"toCode\":\"\",\"updateTime\":1653957062000,\"type\":1,\"parentId\":2,\"path\":\"sysLoginLog\",\"sortValue\":0,\"component\":\"auth/sysLoginLog/list\",\"isDeleted\":0,\"children\":[{\"code\":\"bnt.sysLoginLog.list\",\"select\":false,\"level\":3,\"toCode\":\"\",\"updateTime\":1653957062000,\"type\":1,\"parentId\":32,\"isDeleted\":0,\"children\":[],\"createTime\":1653554191000,\"param\":{},\"name\":\"查看\",\"id\":33,\"status\":1}],\"createTime\":1653554173000,\"param\":{},\"name\":\"登录日志\",\"perms\":\" bnt.sysLoginLog.list\",\"id\":32,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-31 09:42:15', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (33, '菜单管理', 'INSERT', 'com.atguigu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '127.0.0.1', '{\"select\":false,\"icon\":\"\",\"type\":0,\"parentId\":2,\"path\":\"log\",\"sortValue\":1,\"component\":\"\",\"param\":{},\"name\":\"日志管理\",\"perms\":\"\",\"id\":34,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-31 13:23:07', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (34, '菜单管理', 'INSERT', 'com.atguigu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '127.0.0.1', '{\"select\":false,\"visible\":1,\"icon\":\"\",\"type\":0,\"parentId\":0,\"path\":\"order\",\"sortValue\":1,\"component\":\"Layout\",\"param\":{},\"name\":\"订单管理\",\"perms\":\"\",\"id\":35,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-31 13:57:50', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (35, '菜单管理', 'INSERT', 'com.atguigu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '127.0.0.1', '{\"select\":false,\"visible\":1,\"icon\":\"\",\"type\":1,\"parentId\":35,\"path\":\"orderInfo\",\"sortValue\":1,\"component\":\"order/orderInfo/list\",\"param\":{},\"name\":\"订单列表\",\"perms\":\"bnt.orderInfo.list\",\"id\":36,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-05-31 13:58:37', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (36, '岗位管理', 'INSERT', 'com.atguigu.system.controller.SysPostController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysPost/save', '127.0.0.1', '{\"param\":{},\"name\":\"运营总监\",\"description\":\"\",\"postCode\":\"yyzj\",\"id\":8,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-06-08 17:14:21', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (37, '角色管理', 'INSERT', 'com.atguigu.system.controller.SysRoleController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysRole/save', '127.0.0.1', '{\"param\":{},\"roleCode\":\"\",\"roleName\":\"\",\"id\":8}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-06-08 17:39:04', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (38, '角色管理', 'UPDATE', 'com.atguigu.system.controller.SysRoleController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysRole/update', '127.0.0.1', '{\"isDeleted\":0,\"createTime\":1654681144000,\"param\":{},\"roleCode\":\"\",\"roleName\":\"\",\"updateTime\":1654681144000,\"id\":8}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-06-08 17:39:08', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (39, '角色管理', 'UPDATE', 'com.atguigu.system.controller.SysRoleController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysRole/update', '127.0.0.1', '{\"isDeleted\":0,\"createTime\":1654681144000,\"param\":{},\"roleCode\":\"\",\"roleName\":\"\",\"updateTime\":1654681144000,\"id\":8}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-06-08 17:39:41', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (40, '角色管理', 'UPDATE', 'com.atguigu.system.controller.SysRoleController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysRole/update', '127.0.0.1', '{\"isDeleted\":0,\"createTime\":1654681144000,\"param\":{},\"roleCode\":\"yhgly\",\"roleName\":\"用户管理员\",\"updateTime\":1654681144000,\"id\":8}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-06-08 17:42:46', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (41, '菜单管理', 'INSERT', 'com.atguigu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '127.0.0.1', '{\"select\":false,\"icon\":\"el-icon-phone\",\"type\":0,\"parentId\":0,\"path\":\"order\",\"sortValue\":1,\"component\":\"Layout\",\"param\":{},\"name\":\"订单管理\",\"perms\":\"\",\"id\":35,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-06-09 08:50:13', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (42, '菜单管理', 'UPDATE', 'com.atguigu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '127.0.0.1', '{\"select\":false,\"icon\":\"el-icon-phone\",\"updateTime\":1654735813000,\"type\":0,\"parentId\":0,\"path\":\"order\",\"sortValue\":1,\"component\":\"Layout\",\"isDeleted\":0,\"children\":[],\"createTime\":1654735813000,\"param\":{},\"name\":\"订单管理\",\"perms\":\"\",\"id\":35,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-06-09 08:50:22', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (43, '菜单管理', 'INSERT', 'com.atguigu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '127.0.0.1', '{\"select\":false,\"icon\":\"el-icon-s-help\",\"type\":1,\"parentId\":35,\"path\":\"orderInfo\",\"sortValue\":1,\"component\":\"order/orderInfo/list\",\"param\":{},\"name\":\"订单列表\",\"perms\":\"bnt.orderInfo.list\",\"id\":36,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-06-09 08:51:22', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (44, '菜单管理', 'INSERT', 'com.atguigu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '127.0.0.1', '{\"select\":false,\"icon\":\"\",\"type\":2,\"parentId\":36,\"path\":\"\",\"sortValue\":1,\"component\":\"\",\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.add\",\"id\":37,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-06-09 08:52:37', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (45, '菜单管理', 'DELETE', 'com.atguigu.system.controller.SysMenuController.remove()', 'DELETE', 'MANAGE', 'admin', '', '/admin/system/sysMenu/remove/37', '127.0.0.1', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-06-09 08:53:01', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (46, '菜单管理', 'DELETE', 'com.atguigu.system.controller.SysMenuController.remove()', 'DELETE', 'MANAGE', 'admin', '', '/admin/system/sysMenu/remove/36', '127.0.0.1', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-06-09 08:53:04', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (47, '菜单管理', 'DELETE', 'com.atguigu.system.controller.SysMenuController.remove()', 'DELETE', 'MANAGE', 'admin', '', '/admin/system/sysMenu/remove/35', '127.0.0.1', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-06-09 08:53:06', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (48, '菜单管理', 'UPDATE', 'com.atguigu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '127.0.0.1', '{\"select\":false,\"icon\":\"el-icon-s-custom\",\"updateTime\":1654737767000,\"type\":1,\"parentId\":2,\"path\":\"sysUser\",\"sortValue\":1,\"component\":\"system/sysUser/list\",\"isDeleted\":0,\"children\":[{\"select\":false,\"updateTime\":1654737758000,\"type\":2,\"parentId\":3,\"sortValue\":1,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysUser.list\",\"id\":6,\"status\":1},{\"select\":false,\"updateTime\":1654737758000,\"type\":2,\"parentId\":3,\"sortValue\":1,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.sysUser.add\",\"id\":7,\"status\":1},{\"select\":false,\"updateTime\":1654737758000,\"type\":2,\"parentId\":3,\"sortValue\":1,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"修改\",\"perms\":\"bnt.sysUser.update\",\"id\":8,\"status\":1},{\"select\":false,\"updateTime\":1654737758000,\"type\":2,\"parentId\":3,\"sortValue\":1,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"删除\",\"perms\":\"bnt.sysUser.remove\",\"id\":9,\"status\":1},{\"select\":false,\"updateTime\":1654737758000,\"type\":2,\"parentId\":3,\"sortValue\":1,\"isDeleted\":0,\"children\":[],\"createTime\":1653297272000,\"param\":{},\"name\":\"分配角色\",\"perms\":\"bnt.sysUser.assignRole\",\"id\":18,\"status\":1}],\"createTime\":1622455537000,\"param\":{},\"name\":\"用户管理\",\"perms\":\"\",\"id\":3,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-06-09 09:24:01', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (49, '菜单管理', 'UPDATE', 'com.atguigu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '127.0.0.1', '{\"select\":false,\"icon\":\"el-icon-user-solid\",\"updateTime\":1654737768000,\"type\":1,\"parentId\":2,\"path\":\"sysRole\",\"sortValue\":1,\"component\":\"system/sysRole/list\",\"isDeleted\":0,\"children\":[{\"select\":false,\"updateTime\":1654737758000,\"type\":2,\"parentId\":4,\"sortValue\":1,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysRole.list\",\"id\":10,\"status\":1},{\"select\":false,\"updateTime\":1654737758000,\"type\":2,\"parentId\":4,\"sortValue\":1,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.sysRole.add\",\"id\":11,\"status\":1},{\"select\":false,\"updateTime\":1654737758000,\"type\":2,\"parentId\":4,\"sortValue\":1,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"修改\",\"perms\":\"bnt.sysRole.update\",\"id\":12,\"status\":1},{\"select\":false,\"updateTime\":1654737758000,\"type\":2,\"parentId\":4,\"sortValue\":1,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"删除\",\"perms\":\"bnt.sysRole.remove\",\"id\":13,\"status\":1},{\"select\":false,\"updateTime\":1654737758000,\"type\":2,\"parentId\":4,\"path\":\"\",\"sortValue\":1,\"component\":\"\",\"isDeleted\":0,\"children\":[],\"createTime\":1653297494000,\"param\":{},\"name\":\"分配权限\",\"perms\":\"bnt.sysRole.assignAuth\",\"id\":19,\"status\":1}],\"createTime\":1622455537000,\"param\":{},\"name\":\"角色管理\",\"perms\":\"\",\"id\":4,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-06-09 09:24:10', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (50, '菜单管理', 'UPDATE', 'com.atguigu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '127.0.0.1', '{\"select\":false,\"icon\":\"el-icon-s-unfold\",\"updateTime\":1654737769000,\"type\":1,\"parentId\":2,\"path\":\"sysMenu\",\"sortValue\":1,\"component\":\"system/sysMenu/list\",\"isDeleted\":0,\"children\":[{\"select\":false,\"updateTime\":1654737758000,\"type\":2,\"parentId\":5,\"sortValue\":1,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysMenu.list\",\"id\":14,\"status\":1},{\"select\":false,\"updateTime\":1654737758000,\"type\":2,\"parentId\":5,\"sortValue\":1,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.sysMenu.add\",\"id\":15,\"status\":1},{\"select\":false,\"updateTime\":1654737758000,\"type\":2,\"parentId\":5,\"sortValue\":1,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"修改\",\"perms\":\"bnt.sysMenu.update\",\"id\":16,\"status\":1},{\"select\":false,\"updateTime\":1654737758000,\"type\":2,\"parentId\":5,\"sortValue\":1,\"isDeleted\":0,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"删除\",\"perms\":\"bnt.sysMenu.remove\",\"id\":17,\"status\":1}],\"createTime\":1622455537000,\"param\":{},\"name\":\"菜单管理\",\"perms\":\"\",\"id\":5,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-06-09 09:24:21', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (51, '菜单管理', 'UPDATE', 'com.atguigu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '127.0.0.1', '{\"select\":false,\"icon\":\"el-icon-s-operation\",\"updateTime\":1654737776000,\"type\":1,\"parentId\":2,\"path\":\"sysDept\",\"sortValue\":1,\"component\":\"system/sysDept/list\",\"isDeleted\":0,\"children\":[{\"select\":false,\"updateTime\":1654737758000,\"type\":2,\"parentId\":20,\"sortValue\":1,\"isDeleted\":0,\"children\":[],\"createTime\":1653358064000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysDept.list\",\"id\":21,\"status\":1},{\"select\":false,\"updateTime\":1654737758000,\"type\":2,\"parentId\":20,\"sortValue\":1,\"isDeleted\":0,\"children\":[],\"createTime\":1653463887000,\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.sysDept.add\",\"id\":24,\"status\":1},{\"select\":false,\"updateTime\":1654737758000,\"type\":2,\"parentId\":20,\"sortValue\":1,\"isDeleted\":0,\"children\":[],\"createTime\":1653463901000,\"param\":{},\"name\":\"修改\",\"perms\":\"bnt.sysDept.update\",\"id\":25,\"status\":1},{\"select\":false,\"updateTime\":1654737758000,\"type\":2,\"parentId\":20,\"sortValue\":1,\"isDeleted\":0,\"children\":[],\"createTime\":1653463919000,\"param\":{},\"name\":\"删除\",\"perms\":\"bnt.sysDept.remove\",\"id\":26,\"status\":1}],\"createTime\":1653358025000,\"param\":{},\"name\":\"部门管理\",\"perms\":\"\",\"id\":20,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-06-09 09:24:28', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (52, '菜单管理', 'UPDATE', 'com.atguigu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '127.0.0.1', '{\"select\":false,\"icon\":\"el-icon-more-outline\",\"updateTime\":1654737777000,\"type\":1,\"parentId\":2,\"path\":\"sysPost\",\"sortValue\":1,\"component\":\"system/sysPost/list\",\"isDeleted\":0,\"children\":[{\"select\":false,\"updateTime\":1654737758000,\"type\":2,\"parentId\":22,\"sortValue\":1,\"isDeleted\":0,\"children\":[],\"createTime\":1653359145000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysPost.list\",\"id\":23,\"status\":1},{\"select\":false,\"updateTime\":1654737758000,\"type\":2,\"parentId\":22,\"sortValue\":1,\"isDeleted\":0,\"children\":[],\"createTime\":1653463964000,\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.sysPost.add\",\"id\":27,\"status\":1},{\"select\":false,\"updateTime\":1654737758000,\"type\":2,\"parentId\":22,\"sortValue\":1,\"isDeleted\":0,\"children\":[],\"createTime\":1653463978000,\"param\":{},\"name\":\"修改\",\"perms\":\"bnt.sysPost.update\",\"id\":28,\"status\":1},{\"select\":false,\"updateTime\":1654737758000,\"type\":2,\"parentId\":22,\"sortValue\":1,\"isDeleted\":0,\"children\":[],\"createTime\":1653463991000,\"param\":{},\"name\":\"删除\",\"perms\":\"bnt.sysPost.remove\",\"id\":29,\"status\":1}],\"createTime\":1653359130000,\"param\":{},\"name\":\"岗位管理\",\"perms\":\"\",\"id\":22,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-06-09 09:24:35', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (53, '菜单管理', 'UPDATE', 'com.atguigu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '127.0.0.1', '{\"select\":false,\"icon\":\"el-icon-tickets\",\"updateTime\":1653974966000,\"type\":0,\"parentId\":2,\"path\":\"log\",\"sortValue\":1,\"component\":\"ParentView\",\"isDeleted\":0,\"children\":[{\"select\":false,\"updateTime\":1654737785000,\"type\":1,\"parentId\":34,\"path\":\"sysOperLog\",\"sortValue\":1,\"component\":\"system/sysOperLog/list\",\"isDeleted\":0,\"children\":[{\"select\":false,\"updateTime\":1654737758000,\"type\":2,\"parentId\":30,\"sortValue\":1,\"isDeleted\":0,\"children\":[],\"createTime\":1653552617000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysOperLog.list\",\"id\":31,\"status\":1}],\"createTime\":1653552599000,\"param\":{},\"name\":\"操作日志\",\"perms\":\"\",\"id\":30,\"status\":1},{\"select\":false,\"updateTime\":1654737787000,\"type\":1,\"parentId\":34,\"path\":\"sysLoginLog\",\"sortValue\":1,\"component\":\"system/sysLoginLog/list\",\"isDeleted\":0,\"children\":[{\"select\":false,\"updateTime\":1654737758000,\"type\":2,\"parentId\":32,\"sortValue\":1,\"isDeleted\":0,\"children\":[],\"createTime\":1653554191000,\"param\":{},\"name\":\"查看\",\"id\":33,\"status\":1}],\"createTime\":1653554173000,\"param\":{},\"name\":\"登录日志\",\"perms\":\"\",\"id\":32,\"status\":1}],\"createTime\":1653974587000,\"param\":{},\"name\":\"日志管理\",\"perms\":\"\",\"id\":34,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-06-09 09:24:46', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (54, '菜单管理', 'UPDATE', 'com.atguigu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '127.0.0.1', '{\"select\":false,\"icon\":\"el-icon-document-remove\",\"updateTime\":1654737785000,\"type\":1,\"parentId\":34,\"path\":\"sysOperLog\",\"sortValue\":1,\"component\":\"system/sysOperLog/list\",\"isDeleted\":0,\"children\":[{\"select\":false,\"updateTime\":1654737758000,\"type\":2,\"parentId\":30,\"sortValue\":1,\"isDeleted\":0,\"children\":[],\"createTime\":1653552617000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysOperLog.list\",\"id\":31,\"status\":1}],\"createTime\":1653552599000,\"param\":{},\"name\":\"操作日志\",\"perms\":\"\",\"id\":30,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-06-09 09:24:55', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (55, '菜单管理', 'UPDATE', 'com.atguigu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '127.0.0.1', '{\"select\":false,\"icon\":\"el-icon-s-goods\",\"updateTime\":1654737787000,\"type\":1,\"parentId\":34,\"path\":\"sysLoginLog\",\"sortValue\":1,\"component\":\"system/sysLoginLog/list\",\"isDeleted\":0,\"children\":[{\"select\":false,\"updateTime\":1654737758000,\"type\":2,\"parentId\":32,\"sortValue\":1,\"isDeleted\":0,\"children\":[],\"createTime\":1653554191000,\"param\":{},\"name\":\"查看\",\"id\":33,\"status\":1}],\"createTime\":1653554173000,\"param\":{},\"name\":\"登录日志\",\"perms\":\"\",\"id\":32,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-06-09 09:25:07', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (56, '用户管理', 'DELETE', 'com.atguigu.system.controller.SysUserController.remove()', 'DELETE', 'MANAGE', 'admin', '', '/admin/system/sysUser/remove/4', '127.0.0.1', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-06-09 09:25:21', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (57, '菜单管理', 'UPDATE', 'com.atguigu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '127.0.0.1', '{\"select\":false,\"updateTime\":1654737758000,\"type\":2,\"parentId\":4,\"path\":\"assignAuth\",\"sortValue\":1,\"component\":\"system/sysRole/assignAuth\",\"isDeleted\":0,\"children\":[],\"createTime\":1653297494000,\"param\":{},\"name\":\"分配权限\",\"perms\":\"bnt.sysRole.assignAuth\",\"id\":19,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-06-09 09:26:07', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (58, '角色管理', 'ASSGIN', 'com.atguigu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '127.0.0.1', '{\"roleId\":2,\"menuIdList\":[2,3,6,7,8,5,14,20,21]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-06-09 09:26:34', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (59, '菜单管理', 'INSERT', 'com.atguigu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '127.0.0.1', '{\"select\":false,\"icon\":\"el-icon-s-help\",\"type\":0,\"parentId\":0,\"path\":\"vod\",\"sortValue\":1,\"component\":\"Layout\",\"param\":{},\"name\":\"点播管理\",\"perms\":\"\",\"id\":35,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-06-10 15:26:53', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (60, '菜单管理', 'INSERT', 'com.atguigu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '127.0.0.1', '{\"select\":false,\"icon\":\"el-icon-phone\",\"type\":1,\"parentId\":35,\"path\":\"teacher/list\",\"sortValue\":1,\"component\":\"vod/teacher/list\",\"param\":{},\"name\":\"讲师列表\",\"perms\":\"\",\"id\":36,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-06-10 15:27:38', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (61, '菜单管理', 'INSERT', 'com.atguigu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '127.0.0.1', '{\"select\":false,\"icon\":\"\",\"type\":2,\"parentId\":36,\"path\":\"teacher/create\",\"sortValue\":1,\"component\":\"vod/teacher/form\",\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.teacher.add\",\"id\":37,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-06-10 15:28:27', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (62, '菜单管理', 'INSERT', 'com.atguigu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '127.0.0.1', '{\"select\":false,\"icon\":\"\",\"type\":2,\"parentId\":36,\"path\":\"teacher/edit/:id\",\"sortValue\":1,\"component\":\"vod/teacher/form\",\"param\":{},\"name\":\"修改\",\"perms\":\"bnt.teacher.update\",\"id\":38,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-06-10 15:29:13', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (63, '菜单管理', 'INSERT', 'com.atguigu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '127.0.0.1', '{\"select\":false,\"icon\":\"\",\"type\":2,\"parentId\":36,\"path\":\"\",\"sortValue\":1,\"component\":\"\",\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.teacher.list\",\"id\":39,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2022-06-10 15:35:30', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (64, '审批专辑', 'STATUS', 'com.atguigu.tingshu.album.controller.AlbumInfoController.approve()', 'GET', 'MANAGE', 'admin', '', '/admin/album/albumInfo/approve/1592/0301', '154.9.225.93', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-23 11:45:35', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (65, '审批专辑', 'STATUS', 'com.atguigu.tingshu.album.controller.AlbumInfoController.approve()', 'GET', 'MANAGE', 'admin', '', '/admin/album/albumInfo/approve/1586/0301', '154.9.225.93', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-23 11:48:01', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (66, '审批专辑', 'STATUS', 'com.atguigu.tingshu.album.controller.AlbumInfoController.approve()', 'GET', 'MANAGE', 'admin', '', '/admin/album/albumInfo/approve/1586/0301', '154.9.225.83', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-23 11:48:29', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (67, '审批专辑', 'STATUS', 'com.atguigu.tingshu.album.controller.AlbumInfoController.approve()', 'GET', 'MANAGE', 'admin', '', '/admin/album/albumInfo/approve/1592/0302', '154.9.225.93', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-23 11:50:40', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (68, '审批专辑', 'STATUS', 'com.atguigu.tingshu.album.controller.AlbumInfoController.approve()', 'GET', 'MANAGE', 'admin', '', '/admin/album/albumInfo/approve/1592/0301', '154.9.225.83', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-23 11:52:11', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (69, '审批专辑', 'STATUS', 'com.atguigu.tingshu.album.controller.AlbumInfoController.approve()', 'GET', 'MANAGE', 'admin', '', '/admin/album/albumInfo/approve/1592/0302', '154.9.225.93', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-23 11:53:36', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (70, '审批专辑', 'STATUS', 'com.atguigu.tingshu.album.controller.AlbumInfoController.approve()', 'GET', 'MANAGE', 'admin', '', '/admin/album/albumInfo/approve/1592/0302', '154.9.225.83', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-23 14:47:51', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (71, '审批专辑', 'STATUS', 'com.atguigu.tingshu.album.controller.AlbumInfoController.approve()', 'GET', 'MANAGE', 'admin', '', '/admin/album/albumInfo/approve/1592/0301', '154.9.225.93', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-23 14:48:15', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (72, '审批声音', 'STATUS', 'com.atguigu.tingshu.album.controller.TrackInfoController.approve()', 'GET', 'MANAGE', 'admin', '', '/admin/album/trackInfo/approve/51941/0502', '154.9.225.93', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-23 15:21:05', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (73, '审批声音', 'STATUS', 'com.atguigu.tingshu.album.controller.TrackInfoController.approve()', 'GET', 'MANAGE', 'admin', '', '/admin/album/trackInfo/approve/51941/0501', '154.9.225.93', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-23 15:21:19', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (74, '用户管理', 'STATUS', 'com.atguigu.tingshu.system.controller.SysUserController.updateStatus()', 'GET', 'MANAGE', 'admin', '', '/admin/system/sysUser/updateStatus/2/1', '154.9.225.83', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-24 15:22:01', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (75, '用户管理', 'STATUS', 'com.atguigu.tingshu.system.controller.SysUserController.updateStatus()', 'GET', 'MANAGE', 'admin', '', '/admin/system/sysUser/updateStatus/1/1', '154.9.225.93', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-24 15:22:05', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (76, '用户管理', 'STATUS', 'com.atguigu.tingshu.system.controller.SysUserController.updateStatus()', 'GET', 'MANAGE', 'admin', '', '/admin/system/sysUser/updateStatus/3/1', '154.9.225.83', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-24 15:22:07', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (77, '用户管理', 'STATUS', 'com.atguigu.tingshu.system.controller.SysUserController.updateStatus()', 'GET', 'MANAGE', 'admin', '', '/admin/system/sysUser/updateStatus/3/0', '154.9.225.83', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-24 15:22:54', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (78, '用户管理', 'STATUS', 'com.atguigu.tingshu.system.controller.SysUserController.updateStatus()', 'GET', 'MANAGE', 'admin', '', '/admin/system/sysUser/updateStatus/3/1', '154.9.225.83', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-24 15:22:58', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (79, '用户管理', 'STATUS', 'com.atguigu.tingshu.system.controller.SysUserController.updateStatus()', 'GET', 'MANAGE', 'admin', '', '/admin/system/sysUser/updateStatus/3/0', '154.9.225.93', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-24 15:23:12', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (80, '用户管理', 'STATUS', 'com.atguigu.tingshu.system.controller.SysUserController.updateStatus()', 'GET', 'MANAGE', 'admin', '', '/admin/system/sysUser/updateStatus/3/1', '154.9.225.93', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-24 15:23:17', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (81, '用户管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysUserController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysUser/update', '154.9.225.93', '{\"deptName\":\"大数据学科\",\"deptId\":1022,\"headUrl\":\"http://r61cnlsfq.hn-bkt.clouddn.com/b09b3467-3d99-437a-bd2e-dd8c9be92bb8\",\"postId\":6,\"roleList\":[],\"password\":\"96e79218965eb72c92a549dd5a330112\",\"createTime\":1644287738000,\"param\":{},\"phone\":\"15010546381\",\"postName\":\"总经理\",\"name\":\"王倩倩1\",\"id\":2,\"status\":1,\"username\":\"wangqq\"}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-24 16:51:07', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (82, '用户管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysUserController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysUser/update', '154.9.225.83', '{\"deptName\":\"大数据学科\",\"deptId\":1022,\"headUrl\":\"http://r61cnlsfq.hn-bkt.clouddn.com/b09b3467-3d99-437a-bd2e-dd8c9be92bb8\",\"postId\":6,\"roleList\":[],\"password\":\"96e79218965eb72c92a549dd5a330112\",\"createTime\":1644287738000,\"param\":{},\"phone\":\"15010546381\",\"postName\":\"总经理\",\"name\":\"王倩倩\",\"id\":2,\"status\":1,\"username\":\"wangqq\"}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-24 16:51:22', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (83, '用户管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysUserController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysUser/save', '154.9.225.93', '{\"deptId\":1022,\"postId\":6,\"password\":\"e10adc3949ba59abbe56e057f20f883e\",\"param\":{},\"phone\":\"17796639675\",\"name\":\"ceshi\",\"id\":4,\"username\":\"ceshi\"}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-24 18:20:43', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (84, '用户管理', 'STATUS', 'com.atguigu.tingshu.system.controller.SysUserController.updateStatus()', 'GET', 'MANAGE', 'admin', '', '/admin/system/sysUser/updateStatus/4/0', '154.9.225.83', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-24 18:20:47', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (85, '角色管理', 'DELETE', 'com.atguigu.tingshu.system.controller.SysRoleController.remove()', 'DELETE', 'MANAGE', 'admin', '', '/admin/system/sysRole/remove/4', '154.9.225.93', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-24 18:22:00', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (86, '角色管理', 'DELETE', 'com.atguigu.tingshu.system.controller.SysRoleController.batchRemove()', 'DELETE', 'MANAGE', 'admin', '', '/admin/system/sysRole/batchRemove', '154.9.225.83', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-24 18:22:25', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (87, '用户管理', 'STATUS', 'com.atguigu.tingshu.system.controller.SysUserController.updateStatus()', 'GET', 'MANAGE', 'admin', '', '/admin/system/sysUser/updateStatus/4/1', '154.9.225.83', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-24 18:22:32', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (88, '角色管理', 'DELETE', 'com.atguigu.tingshu.system.controller.SysRoleController.remove()', 'DELETE', 'MANAGE', 'admin', '', '/admin/system/sysRole/remove/4', '154.9.225.93', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-24 18:22:35', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (89, '角色管理', 'DELETE', 'com.atguigu.tingshu.system.controller.SysRoleController.batchRemove()', 'DELETE', 'MANAGE', 'admin', '', '/admin/system/sysRole/batchRemove', '154.9.225.83', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-24 18:22:46', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (90, '用户管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysUserController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysUser/save', '154.9.225.83', '{\"deptId\":1024,\"postId\":6,\"password\":\"e10adc3949ba59abbe56e057f20f883e\",\"param\":{},\"phone\":\"17796639677\",\"name\":\"ceshi2\",\"id\":5,\"username\":\"ceshi2\"}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-24 18:26:08', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (91, '用户管理', 'STATUS', 'com.atguigu.tingshu.system.controller.SysUserController.updateStatus()', 'GET', 'MANAGE', 'admin', '', '/admin/system/sysUser/updateStatus/5/0', '154.9.225.93', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-24 18:26:11', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (92, '用户管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysRoleController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysRole/doAssign', '154.9.225.93', '{\"roleIdList\":[3],\"userId\":5}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 09:03:08', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (93, '用户管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysRoleController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysRole/doAssign', '154.9.225.93', '{\"roleIdList\":[1,2,3],\"userId\":5}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 09:04:15', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (94, '用户管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysRoleController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysRole/doAssign', '154.9.225.93', '{\"roleIdList\":[3,1,2],\"userId\":5}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 09:04:24', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (95, '角色管理', 'DELETE', 'com.atguigu.tingshu.system.controller.SysRoleController.batchRemove()', 'DELETE', 'MANAGE', 'admin', '', '/admin/system/sysRole/batchRemove', '154.9.225.93', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 09:04:34', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (96, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '1.203.111.24', '{\"roleId\":3,\"menuIdList\":[2,3,6,7,8,9,18,4,10,11,12,13,19,5,14,15,16,17,20,21,24,25,26,22,23,27,28,29,34,30,31,32,33]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 11:04:54', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (97, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '1.203.111.24', '{\"roleId\":3,\"menuIdList\":[2,3,6,7,8,9,18,4,10,11,12,13,19,5,14,15,16,17,20,21,24,25,26,22,23,27,28,29,34,30,31,32,33]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 11:05:03', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (98, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '1.203.111.24', '{\"roleId\":3,\"menuIdList\":[2,3,6,7,8,9,18,4,10,11,12,13,19,5,14,15,16,17,20,21,24,25,26,22,23,27,28,29,34,30,31,32,33]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 11:05:45', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (99, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '1.203.111.24', '{\"roleId\":3,\"menuIdList\":[3,6,7,8,9,18]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 11:05:52', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (100, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '1.203.111.24', '{\"roleId\":3,\"menuIdList\":[2,3,6,7,8,9,18,4,10,11,12,13,19,5,14,15,16,17,20,21,24,25,26,22,23,27,28,29,34,30,31,32,33]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 11:05:59', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (101, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '1.203.111.24', '{\"roleId\":2,\"menuIdList\":[4,10,11,12,13,19]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 11:12:08', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (102, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '1.203.111.24', '{\"roleId\":2,\"menuIdList\":[11,12,13,19]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 11:12:12', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (103, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '1.203.111.24', '{\"roleId\":2,\"menuIdList\":[2,3,6,7,8,9,18,4,10,11,12,13,19,5,14,15,16,17,20,21,24,25,26,22,23,27,28,29,34,30,31,32,33]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 11:12:22', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (104, '角色管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysRoleController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysRole/save', '1.203.111.24', '{\"param\":{},\"roleCode\":\"ces\",\"roleName\":\"测试\",\"id\":9}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 11:20:19', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (105, '角色管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysRoleController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysRole/update', '1.203.111.24', '{\"createTime\":1685071219000,\"param\":{},\"roleCode\":\"ces2\",\"roleName\":\"测试2\",\"id\":9}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 11:20:23', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (106, '角色管理', 'DELETE', 'com.atguigu.tingshu.system.controller.SysRoleController.remove()', 'DELETE', 'MANAGE', 'admin', '', '/admin/system/sysRole/remove/9', '1.203.111.24', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 11:20:32', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (107, '角色管理', 'DELETE', 'com.atguigu.tingshu.system.controller.SysRoleController.batchRemove()', 'DELETE', 'MANAGE', 'admin', '', '/admin/system/sysRole/batchRemove', '1.203.111.24', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 11:24:00', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (108, '角色管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysRoleController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysRole/save', '1.203.111.24', '{\"param\":{},\"roleCode\":\"1\",\"roleName\":\"测试\",\"id\":10}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 11:24:18', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (109, '角色管理', 'DELETE', 'com.atguigu.tingshu.system.controller.SysRoleController.batchRemove()', 'DELETE', 'MANAGE', 'admin', '', '/admin/system/sysRole/batchRemove', '1.203.111.24', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 11:24:25', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (110, '角色管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysRoleController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysRole/save', '1.203.111.24', '{\"param\":{},\"roleCode\":\"1\",\"roleName\":\"测试\",\"id\":11}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 11:24:33', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (111, '角色管理', 'DELETE', 'com.atguigu.tingshu.system.controller.SysRoleController.batchRemove()', 'DELETE', 'MANAGE', 'admin', '', '/admin/system/sysRole/batchRemove', '1.203.111.24', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 11:24:41', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (112, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '1.203.111.24', '{\"roleId\":2,\"menuIdList\":[7,8,9,18,4,10,11,12,13,19,5,14,15,16,17,20,21,24,25,26,22,23,27,28,29,34,30,31,32,33]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 11:32:29', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (113, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '1.203.111.24', '{\"roleId\":2,\"menuIdList\":[2,3,6,7,8,9,18,4,10,11,12,13,19,5,14,15,16,17,20,21,24,25,26,22,23,27,28,29,34,30,31,32,33]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 11:32:36', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (114, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '1.203.111.24', '{\"select\":false,\"icon\":\"el-icon-s-custom\",\"type\":1,\"parentId\":2,\"path\":\"sysUser\",\"sortValue\":1,\"component\":\"system/sysUser/list\",\"children\":[{\"select\":false,\"type\":2,\"parentId\":3,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysUser.list\",\"id\":6,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":3,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.sysUser.add\",\"id\":7,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":3,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"修改\",\"perms\":\"bnt.sysUser.update\",\"id\":8,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":3,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"删除\",\"perms\":\"bnt.sysUser.remove\",\"id\":9,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":3,\"sortValue\":1,\"children\":[],\"createTime\":1653297272000,\"param\":{},\"name\":\"分配角色\",\"perms\":\"bnt.sysUser.assignRole\",\"id\":18,\"status\":1}],\"createTime\":1622455537000,\"param\":{},\"name\":\"用户管理\",\"perms\":\"\",\"id\":3,\"status\":0}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 14:06:17', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (115, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '1.203.111.24', '{\"select\":false,\"icon\":\"el-icon-s-custom\",\"type\":1,\"parentId\":2,\"path\":\"sysUser\",\"sortValue\":1,\"component\":\"system/sysUser/list\",\"children\":[{\"select\":false,\"type\":2,\"parentId\":3,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysUser.list\",\"id\":6,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":3,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.sysUser.add\",\"id\":7,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":3,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"修改\",\"perms\":\"bnt.sysUser.update\",\"id\":8,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":3,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"删除\",\"perms\":\"bnt.sysUser.remove\",\"id\":9,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":3,\"sortValue\":1,\"children\":[],\"createTime\":1653297272000,\"param\":{},\"name\":\"分配角色\",\"perms\":\"bnt.sysUser.assignRole\",\"id\":18,\"status\":1}],\"createTime\":1622455537000,\"param\":{},\"name\":\"用户管理\",\"perms\":\"\",\"id\":3,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 14:06:21', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (116, '菜单管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '154.9.225.83', '{\"select\":false,\"type\":2,\"parentId\":2,\"isHide\":0,\"sortValue\":1,\"param\":{},\"name\":\"测试\",\"perms\":\"ces\",\"id\":36,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 17:27:53', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (117, '菜单管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '154.9.225.93', '{\"select\":false,\"type\":2,\"parentId\":2,\"isHide\":0,\"sortValue\":1,\"param\":{},\"name\":\"测试\",\"perms\":\"ces\",\"id\":37,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 17:30:40', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (118, '菜单管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '154.9.225.93', '{\"select\":false,\"type\":2,\"parentId\":2,\"isHide\":0,\"sortValue\":1,\"param\":{},\"name\":\"bnt.sysUser.list\",\"perms\":\"bnt.sysUser.list\",\"id\":38,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 17:32:30', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (119, '菜单管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '154.9.225.93', '{\"select\":false,\"type\":0,\"parentId\":4,\"isHide\":0,\"sortValue\":1,\"component\":\"ces1\",\"param\":{},\"name\":\"ces\",\"id\":39,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 17:33:37', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (120, '菜单管理', 'DELETE', 'com.atguigu.tingshu.system.controller.SysMenuController.remove()', 'DELETE', 'MANAGE', 'admin', '', '/admin/system/sysMenu/remove/36', '154.9.225.93', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 17:41:40', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (121, '菜单管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '154.9.225.83', '{\"select\":false,\"icon\":\"AddLocation\",\"type\":0,\"parentId\":0,\"isHide\":0,\"path\":\"ce\",\"sortValue\":1,\"component\":\"ce\",\"activeMenu\":\"ce\",\"param\":{},\"name\":\"ces\",\"id\":40,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 17:41:53', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (122, '菜单管理', 'DELETE', 'com.atguigu.tingshu.system.controller.SysMenuController.remove()', 'DELETE', 'MANAGE', 'admin', '', '/admin/system/sysMenu/remove/37', '154.9.225.93', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 17:42:06', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (123, '菜单管理', 'DELETE', 'com.atguigu.tingshu.system.controller.SysMenuController.remove()', 'DELETE', 'MANAGE', 'admin', '', '/admin/system/sysMenu/remove/38', '154.9.225.83', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 17:42:11', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (124, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"icon\":\"AlarmClock\",\"type\":0,\"parentId\":0,\"isHide\":0,\"path\":\"ce\",\"sortValue\":1,\"component\":\"ce\",\"activeMenu\":\"ce\",\"children\":[],\"createTime\":1685094113000,\"param\":{},\"name\":\"ces\",\"id\":40,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 17:42:20', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (125, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"icon\":\"Aim\",\"type\":0,\"parentId\":0,\"isHide\":0,\"path\":\"ce\",\"sortValue\":1,\"component\":\"ce\",\"activeMenu\":\"ce\",\"children\":[],\"createTime\":1685094113000,\"param\":{},\"name\":\"ces\",\"id\":40,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-26 18:21:34', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (126, '部门管理', 'STATUS', 'com.atguigu.tingshu.system.controller.SysDeptController.updateStatus()', 'GET', 'MANAGE', 'admin', '', '/admin/system/sysDept/updateStatus/1/0', '154.9.225.93', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-27 09:08:25', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (127, '部门管理', 'STATUS', 'com.atguigu.tingshu.system.controller.SysDeptController.updateStatus()', 'GET', 'MANAGE', 'admin', '', '/admin/system/sysDept/updateStatus/1/1', '154.9.225.93', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-27 09:08:29', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (128, '部门管理', 'STATUS', 'com.atguigu.tingshu.system.controller.SysDeptController.updateStatus()', 'GET', 'MANAGE', 'admin', '', '/admin/system/sysDept/updateStatus/1/0', '154.9.225.83', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-27 09:08:39', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (129, '部门管理', 'STATUS', 'com.atguigu.tingshu.system.controller.SysDeptController.updateStatus()', 'GET', 'MANAGE', 'admin', '', '/admin/system/sysDept/updateStatus/1/1', '154.9.225.93', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-27 09:08:42', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (130, '用户管理', 'STATUS', 'com.atguigu.tingshu.system.controller.SysUserController.updateStatus()', 'GET', 'MANAGE', 'admin', '', '/admin/system/sysUser/updateStatus/5/1', '154.9.225.93', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-27 09:08:52', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (131, '用户管理', 'STATUS', 'com.atguigu.tingshu.system.controller.SysUserController.updateStatus()', 'GET', 'MANAGE', 'admin', '', '/admin/system/sysUser/updateStatus/5/0', '154.9.225.83', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-27 09:08:54', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (132, '用户管理', 'STATUS', 'com.atguigu.tingshu.system.controller.SysUserController.updateStatus()', 'GET', 'MANAGE', 'admin', '', '/admin/system/sysUser/updateStatus/5/1', '154.9.225.93', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-27 09:08:57', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (133, '部门管理', 'DELETE', 'com.atguigu.tingshu.system.controller.SysDeptController.remove()', 'DELETE', 'MANAGE', 'admin', '', '/admin/system/sysDept/remove/2019', '154.9.225.83', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-27 09:39:47', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (134, '部门管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysDeptController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysDept/update', '154.9.225.93', '{\"leader\":\"测试22\",\"parentId\":1,\"sortValue\":1,\"createTime\":1653379993000,\"param\":{},\"phone\":\"12322\",\"name\":\"测试22\",\"id\":2018,\"treePath\":\",1,1,\",\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-27 09:39:57', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (135, '部门管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysDeptController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysDept/update', '154.9.225.83', '{\"leader\":\"测试22\",\"parentId\":1,\"sortValue\":1,\"createTime\":1653379993000,\"param\":{},\"phone\":\"12322\",\"name\":\"测试22\",\"id\":2018,\"treePath\":\",1,1,\",\"status\":0}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-27 09:40:03', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (136, '部门管理', 'STATUS', 'com.atguigu.tingshu.system.controller.SysDeptController.updateStatus()', 'GET', 'MANAGE', 'admin', '', '/admin/system/sysDept/updateStatus/2018/1', '154.9.225.93', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-27 09:40:11', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (137, '岗位管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysPostController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysPost/save', '154.9.225.93', '{\"param\":{},\"name\":\"测试\",\"description\":\"\",\"postCode\":\"测试\",\"id\":9,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-27 10:26:05', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (138, '岗位管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysPostController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysPost/update', '154.9.225.83', '{\"createTime\":1685154364000,\"param\":{},\"name\":\"测试1\",\"description\":\"\",\"postCode\":\"测试1\",\"id\":9,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-27 10:26:14', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (139, '岗位管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysPostController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysPost/update', '154.9.225.83', '{\"createTime\":1685154364000,\"param\":{},\"name\":\"测试1\",\"description\":\"\",\"postCode\":\"测试1\",\"id\":9,\"status\":0}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-27 10:26:25', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (140, '岗位管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysPostController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysPost/update', '154.9.225.93', '{\"createTime\":1685154364000,\"param\":{},\"name\":\"测试1\",\"description\":\"\",\"postCode\":\"测试1\",\"id\":9,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-27 10:26:32', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (141, '用户管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysRoleController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysRole/doAssign', '154.9.225.83', '{\"roleIdList\":[1,2],\"userId\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-27 11:15:19', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (142, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '154.9.225.93', '{\"roleId\":1,\"menuIdList\":[2,3,6,7,8,9,18,4,10,11,12,13,19,39,5,14,15,16,17,20,21,24,25,26,22,23,27,28,29,34,30,31,32,33]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-27 11:19:34', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (143, '菜单管理', 'DELETE', 'com.atguigu.tingshu.system.controller.SysMenuController.remove()', 'DELETE', 'MANAGE', 'admin', '', '/admin/system/sysMenu/remove/40', '154.9.225.83', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 08:44:32', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (144, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"icon\":\"UserFilled\",\"type\":1,\"parentId\":2,\"isHide\":0,\"path\":\"system/user\",\"sortValue\":1,\"component\":\"system/user/user\",\"children\":[{\"select\":false,\"type\":2,\"parentId\":3,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysUser.list\",\"id\":6,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":3,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.sysUser.add\",\"id\":7,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":3,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"修改\",\"perms\":\"bnt.sysUser.update\",\"id\":8,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":3,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"删除\",\"perms\":\"bnt.sysUser.remove\",\"id\":9,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":3,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653297272000,\"param\":{},\"name\":\"分配角色\",\"perms\":\"bnt.sysUser.assignRole\",\"id\":18,\"status\":1}],\"createTime\":1622455537000,\"param\":{},\"name\":\"用户管理\",\"perms\":\"\",\"id\":3,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 08:49:24', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (145, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"type\":2,\"parentId\":3,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysUser.view\",\"id\":6,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 08:53:17', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (146, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"icon\":\"UserFilled\",\"type\":1,\"parentId\":2,\"isHide\":0,\"path\":\"system/role\",\"sortValue\":2,\"component\":\"/system/role/role\",\"children\":[{\"select\":false,\"type\":2,\"parentId\":4,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysRole.list\",\"id\":10,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":4,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.sysRole.add\",\"id\":11,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":4,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"修改\",\"perms\":\"bnt.sysRole.update\",\"id\":12,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":4,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"删除\",\"perms\":\"bnt.sysRole.remove\",\"id\":13,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":4,\"isHide\":1,\"path\":\"assignAuth\",\"sortValue\":1,\"component\":\"system/sysRole/assignAuth\",\"children\":[],\"createTime\":1653297494000,\"param\":{},\"name\":\"分配权限\",\"perms\":\"bnt.sysRole.assignAuth\",\"id\":19,\"status\":1},{\"select\":false,\"type\":0,\"parentId\":4,\"isHide\":0,\"sortValue\":1,\"component\":\"ces1\",\"children\":[],\"createTime\":1685093616000,\"param\":{},\"name\":\"ces\",\"id\":39,\"status\":1}],\"createTime\":1622455537000,\"param\":{},\"name\":\"角色管理\",\"perms\":\"\",\"id\":4,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 08:54:07', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (147, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.93', '{\"select\":false,\"icon\":\"UserFilled\",\"type\":1,\"parentId\":2,\"isHide\":0,\"path\":\"system/role\",\"sortValue\":2,\"component\":\"system/role/role\",\"children\":[{\"select\":false,\"type\":2,\"parentId\":4,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysRole.list\",\"id\":10,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":4,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.sysRole.add\",\"id\":11,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":4,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"修改\",\"perms\":\"bnt.sysRole.update\",\"id\":12,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":4,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"删除\",\"perms\":\"bnt.sysRole.remove\",\"id\":13,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":4,\"isHide\":1,\"path\":\"assignAuth\",\"sortValue\":1,\"component\":\"system/sysRole/assignAuth\",\"children\":[],\"createTime\":1653297494000,\"param\":{},\"name\":\"分配权限\",\"perms\":\"bnt.sysRole.assignAuth\",\"id\":19,\"status\":1},{\"select\":false,\"type\":0,\"parentId\":4,\"isHide\":0,\"sortValue\":1,\"component\":\"ces1\",\"children\":[],\"createTime\":1685093616000,\"param\":{},\"name\":\"ces\",\"id\":39,\"status\":1}],\"createTime\":1622455537000,\"param\":{},\"name\":\"角色管理\",\"perms\":\"\",\"id\":4,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 08:56:15', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (148, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"type\":2,\"parentId\":4,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysRole.view\",\"id\":10,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 08:56:42', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (149, '菜单管理', 'DELETE', 'com.atguigu.tingshu.system.controller.SysMenuController.remove()', 'DELETE', 'MANAGE', 'admin', '', '/admin/system/sysMenu/remove/39', '154.9.225.93', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 08:56:51', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (150, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"type\":2,\"parentId\":5,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysMenu.view\",\"id\":14,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 08:57:03', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (151, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.93', '{\"select\":false,\"icon\":\"Menu\",\"type\":1,\"parentId\":2,\"isHide\":0,\"path\":\"system/permission\",\"sortValue\":3,\"component\":\"system/permission/permission\",\"children\":[{\"select\":false,\"type\":2,\"parentId\":5,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysMenu.view\",\"id\":14,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":5,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.sysMenu.add\",\"id\":15,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":5,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"修改\",\"perms\":\"bnt.sysMenu.update\",\"id\":16,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":5,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"删除\",\"perms\":\"bnt.sysMenu.remove\",\"id\":17,\"status\":1}],\"createTime\":1622455537000,\"param\":{},\"name\":\"菜单管理\",\"perms\":\"\",\"id\":5,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 08:57:49', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (152, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"type\":2,\"parentId\":20,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653358064000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysDept.view\",\"id\":21,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 08:58:17', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (153, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"icon\":\"el-icon-s-operation\",\"type\":1,\"parentId\":2,\"isHide\":0,\"path\":\"system/department\",\"sortValue\":4,\"component\":\"system/department/department\",\"children\":[{\"select\":false,\"type\":2,\"parentId\":20,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653358064000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysDept.view\",\"id\":21,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":20,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653463887000,\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.sysDept.add\",\"id\":24,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":20,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653463901000,\"param\":{},\"name\":\"修改\",\"perms\":\"bnt.sysDept.update\",\"id\":25,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":20,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653463919000,\"param\":{},\"name\":\"删除\",\"perms\":\"bnt.sysDept.remove\",\"id\":26,\"status\":1}],\"createTime\":1653358025000,\"param\":{},\"name\":\"system/department\",\"perms\":\"\",\"id\":20,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 08:59:36', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (154, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"icon\":\"el-icon-s-operation\",\"type\":1,\"parentId\":2,\"isHide\":0,\"path\":\"system/department\",\"sortValue\":4,\"component\":\"system/department/department\",\"children\":[{\"select\":false,\"type\":2,\"parentId\":20,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653358064000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysDept.view\",\"id\":21,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":20,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653463887000,\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.sysDept.add\",\"id\":24,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":20,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653463901000,\"param\":{},\"name\":\"修改\",\"perms\":\"bnt.sysDept.update\",\"id\":25,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":20,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653463919000,\"param\":{},\"name\":\"删除\",\"perms\":\"bnt.sysDept.remove\",\"id\":26,\"status\":1}],\"createTime\":1653358025000,\"param\":{},\"name\":\"部门管理\",\"perms\":\"\",\"id\":20,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 08:59:51', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (155, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"icon\":\"Menu\",\"type\":1,\"parentId\":2,\"isHide\":0,\"path\":\"system/post\",\"sortValue\":5,\"component\":\"system/post/post\",\"children\":[{\"select\":false,\"type\":2,\"parentId\":22,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653359145000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysPost.list\",\"id\":23,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":22,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653463964000,\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.sysPost.add\",\"id\":27,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":22,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653463978000,\"param\":{},\"name\":\"修改\",\"perms\":\"bnt.sysPost.update\",\"id\":28,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":22,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653463991000,\"param\":{},\"name\":\"删除\",\"perms\":\"bnt.sysPost.remove\",\"id\":29,\"status\":1}],\"createTime\":1653359130000,\"param\":{},\"name\":\"岗位管理\",\"perms\":\"\",\"id\":22,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 09:00:31', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (156, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.93', '{\"select\":false,\"type\":2,\"parentId\":22,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653359145000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysPost.view\",\"id\":23,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 09:00:43', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (157, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"icon\":\"Document\",\"type\":0,\"parentId\":2,\"isHide\":0,\"path\":\"system/log\",\"sortValue\":6,\"component\":\"system/log/operationLog\",\"children\":[{\"select\":false,\"icon\":\"el-icon-document-remove\",\"type\":1,\"parentId\":34,\"isHide\":0,\"path\":\"sysOperLog\",\"sortValue\":7,\"component\":\"system/sysOperLog/list\",\"children\":[{\"select\":false,\"type\":2,\"parentId\":30,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653552617000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysOperLog.list\",\"id\":31,\"status\":1}],\"createTime\":1653552599000,\"param\":{},\"name\":\"操作日志\",\"perms\":\"\",\"id\":30,\"status\":1},{\"select\":false,\"icon\":\"el-icon-s-goods\",\"type\":1,\"parentId\":34,\"isHide\":0,\"path\":\"sysLoginLog\",\"sortValue\":8,\"component\":\"system/sysLoginLog/list\",\"children\":[{\"select\":false,\"type\":2,\"parentId\":32,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653554191000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysLoginLog.list\",\"id\":33,\"status\":1}],\"createTime\":1653554173000,\"param\":{},\"name\":\"登录日志\",\"perms\":\"\",\"id\":32,\"status\":1}],\"createTime\":1653974587000,\"param\":{},\"name\":\"日志管理\",\"perms\":\"\",\"id\":34,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 09:03:08', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (158, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"icon\":\"Menu\",\"type\":1,\"parentId\":2,\"isHide\":0,\"path\":\"system/department\",\"sortValue\":4,\"component\":\"system/department/department\",\"children\":[{\"select\":false,\"type\":2,\"parentId\":20,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653358064000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysDept.view\",\"id\":21,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":20,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653463887000,\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.sysDept.add\",\"id\":24,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":20,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653463901000,\"param\":{},\"name\":\"修改\",\"perms\":\"bnt.sysDept.update\",\"id\":25,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":20,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653463919000,\"param\":{},\"name\":\"删除\",\"perms\":\"bnt.sysDept.remove\",\"id\":26,\"status\":1}],\"createTime\":1653358025000,\"param\":{},\"name\":\"部门管理\",\"perms\":\"\",\"id\":20,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 09:03:31', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (159, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"type\":2,\"parentId\":30,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653552617000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysOperLog.view\",\"id\":31,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 09:03:41', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (160, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.93', '{\"select\":false,\"type\":2,\"parentId\":32,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653554191000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysLoginLog.view\",\"id\":33,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 09:03:57', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (161, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.93', '{\"select\":false,\"icon\":\"DocumentRemove\",\"type\":1,\"parentId\":34,\"isHide\":0,\"path\":\"system/log/operationLog\",\"sortValue\":7,\"component\":\"system/log/operationLog/operationLog\",\"children\":[{\"select\":false,\"type\":2,\"parentId\":30,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653552617000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysOperLog.view\",\"id\":31,\"status\":1}],\"createTime\":1653552599000,\"param\":{},\"name\":\"操作日志\",\"perms\":\"\",\"id\":30,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 09:04:47', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (162, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"icon\":\"DocumentRemove\",\"type\":1,\"parentId\":34,\"isHide\":0,\"path\":\"system/log/loginLog\",\"sortValue\":8,\"component\":\"system/log/loginLog/loginLog\",\"children\":[{\"select\":false,\"type\":2,\"parentId\":32,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653554191000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysLoginLog.view\",\"id\":33,\"status\":1}],\"createTime\":1653554173000,\"param\":{},\"name\":\"登录日志\",\"perms\":\"\",\"id\":32,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 09:05:10', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (163, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"icon\":\"UserFilled\",\"type\":1,\"parentId\":2,\"isHide\":0,\"path\":\"/system/user\",\"sortValue\":1,\"component\":\"/system/user/user\",\"children\":[{\"select\":false,\"type\":2,\"parentId\":3,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysUser.list\",\"id\":6,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":3,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.sysUser.add\",\"id\":7,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":3,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"修改\",\"perms\":\"bnt.sysUser.update\",\"id\":8,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":3,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"删除\",\"perms\":\"bnt.sysUser.remove\",\"id\":9,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":3,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653297272000,\"param\":{},\"name\":\"分配角色\",\"perms\":\"bnt.sysUser.assignRole\",\"id\":18,\"status\":1}],\"createTime\":1622455537000,\"param\":{},\"name\":\"用户管理\",\"perms\":\"\",\"id\":3,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 11:26:43', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (164, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"icon\":\"UserFilled\",\"type\":1,\"parentId\":2,\"isHide\":0,\"path\":\"/system/role\",\"sortValue\":2,\"component\":\"/system/role/role\",\"children\":[{\"select\":false,\"type\":2,\"parentId\":4,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysRole.list\",\"id\":10,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":4,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.sysRole.add\",\"id\":11,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":4,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"修改\",\"perms\":\"bnt.sysRole.update\",\"id\":12,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":4,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"删除\",\"perms\":\"bnt.sysRole.remove\",\"id\":13,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":4,\"isHide\":1,\"path\":\"assignAuth\",\"sortValue\":1,\"component\":\"system/sysRole/assignAuth\",\"children\":[],\"createTime\":1653297494000,\"param\":{},\"name\":\"分配权限\",\"perms\":\"bnt.sysRole.assignAuth\",\"id\":19,\"status\":1}],\"createTime\":1622455537000,\"param\":{},\"name\":\"角色管理\",\"perms\":\"\",\"id\":4,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 11:26:55', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (165, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.93', '{\"select\":false,\"icon\":\"Menu\",\"type\":1,\"parentId\":2,\"isHide\":0,\"path\":\"/system/permission\",\"sortValue\":3,\"component\":\"/system/permission/permission\",\"children\":[{\"select\":false,\"type\":2,\"parentId\":5,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysMenu.list\",\"id\":14,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":5,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.sysMenu.add\",\"id\":15,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":5,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"修改\",\"perms\":\"bnt.sysMenu.update\",\"id\":16,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":5,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"删除\",\"perms\":\"bnt.sysMenu.remove\",\"id\":17,\"status\":1}],\"createTime\":1622455537000,\"param\":{},\"name\":\"菜单管理\",\"perms\":\"\",\"id\":5,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 11:27:15', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (166, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.93', '{\"select\":false,\"icon\":\"Menu\",\"type\":1,\"parentId\":2,\"isHide\":0,\"path\":\"/system/department\",\"sortValue\":4,\"component\":\"/system/department/department\",\"children\":[{\"select\":false,\"type\":2,\"parentId\":20,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653358064000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysDept.list\",\"id\":21,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":20,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653463887000,\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.sysDept.add\",\"id\":24,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":20,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653463901000,\"param\":{},\"name\":\"修改\",\"perms\":\"bnt.sysDept.update\",\"id\":25,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":20,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653463919000,\"param\":{},\"name\":\"删除\",\"perms\":\"bnt.sysDept.remove\",\"id\":26,\"status\":1}],\"createTime\":1653358025000,\"param\":{},\"name\":\"部门管理\",\"perms\":\"\",\"id\":20,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 11:27:52', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (167, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.93', '{\"select\":false,\"icon\":\"Menu\",\"type\":1,\"parentId\":2,\"isHide\":0,\"path\":\"/system/post\",\"sortValue\":5,\"component\":\"/system/post/post\",\"children\":[{\"select\":false,\"type\":2,\"parentId\":22,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653359145000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysPost.list\",\"id\":23,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":22,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653463964000,\"param\":{},\"name\":\"添加\",\"perms\":\"bnt.sysPost.add\",\"id\":27,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":22,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653463978000,\"param\":{},\"name\":\"修改\",\"perms\":\"bnt.sysPost.update\",\"id\":28,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":22,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653463991000,\"param\":{},\"name\":\"删除\",\"perms\":\"bnt.sysPost.remove\",\"id\":29,\"status\":1}],\"createTime\":1653359130000,\"param\":{},\"name\":\"岗位管理\",\"perms\":\"\",\"id\":22,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 11:28:08', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (168, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"icon\":\"Document\",\"type\":0,\"parentId\":2,\"isHide\":0,\"path\":\"/system/log\",\"sortValue\":6,\"component\":\"/system/log/operationLog\",\"children\":[{\"select\":false,\"icon\":\"DocumentRemove\",\"type\":1,\"parentId\":34,\"isHide\":0,\"path\":\"system/log/operationLog\",\"sortValue\":7,\"component\":\"system/log/operationLog/operationLog\",\"children\":[{\"select\":false,\"type\":2,\"parentId\":30,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653552617000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysOperLog.list\",\"id\":31,\"status\":1}],\"createTime\":1653552599000,\"param\":{},\"name\":\"操作日志\",\"perms\":\"\",\"id\":30,\"status\":1},{\"select\":false,\"icon\":\"DocumentRemove\",\"type\":1,\"parentId\":34,\"isHide\":0,\"path\":\"system/log/loginLog\",\"sortValue\":8,\"component\":\"system/log/loginLog/loginLog\",\"children\":[{\"select\":false,\"type\":2,\"parentId\":32,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653554191000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysLoginLog.list\",\"id\":33,\"status\":1}],\"createTime\":1653554173000,\"param\":{},\"name\":\"登录日志\",\"perms\":\"\",\"id\":32,\"status\":1}],\"createTime\":1653974587000,\"param\":{},\"name\":\"日志管理\",\"perms\":\"\",\"id\":34,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 11:28:35', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (169, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.93', '{\"select\":false,\"icon\":\"DocumentRemove\",\"type\":1,\"parentId\":34,\"isHide\":0,\"path\":\"/system/log/operationLog\",\"sortValue\":7,\"component\":\"/system/log/operationLog/operationLog\",\"children\":[{\"select\":false,\"type\":2,\"parentId\":30,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653552617000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysOperLog.list\",\"id\":31,\"status\":1}],\"createTime\":1653552599000,\"param\":{},\"name\":\"操作日志\",\"perms\":\"\",\"id\":30,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 11:28:52', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (170, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.93', '{\"select\":false,\"icon\":\"DocumentRemove\",\"type\":1,\"parentId\":34,\"isHide\":0,\"path\":\"/system/log/loginLog\",\"sortValue\":8,\"component\":\"/system/log/loginLog/loginLog\",\"children\":[{\"select\":false,\"type\":2,\"parentId\":32,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653554191000,\"param\":{},\"name\":\"查看\",\"perms\":\"bnt.sysLoginLog.list\",\"id\":33,\"status\":1}],\"createTime\":1653554173000,\"param\":{},\"name\":\"登录日志\",\"perms\":\"\",\"id\":32,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 11:29:03', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (171, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"type\":2,\"parentId\":3,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"查看列表\",\"perms\":\"bnt.sysUser.list\",\"id\":6,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 11:33:44', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (172, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.93', '{\"select\":false,\"type\":2,\"parentId\":4,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"查看列表\",\"perms\":\"bnt.sysRole.list\",\"id\":10,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 11:34:23', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (173, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.93', '{\"select\":false,\"type\":2,\"parentId\":5,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1622455537000,\"param\":{},\"name\":\"查看列表\",\"perms\":\"bnt.sysMenu.list\",\"id\":14,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 11:34:37', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (174, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"type\":2,\"parentId\":20,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653358064000,\"param\":{},\"name\":\"查看列表\",\"perms\":\"bnt.sysDept.list\",\"id\":21,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 11:34:47', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (175, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"type\":2,\"parentId\":22,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653359145000,\"param\":{},\"name\":\"查看列表\",\"perms\":\"bnt.sysPost.list\",\"id\":23,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 11:35:00', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (176, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.93', '{\"select\":false,\"type\":2,\"parentId\":30,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653552617000,\"param\":{},\"name\":\"查看列表\",\"perms\":\"bnt.sysOperLog.list\",\"id\":31,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 11:35:13', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (177, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"type\":2,\"parentId\":32,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1653554191000,\"param\":{},\"name\":\"查看列表\",\"perms\":\"bnt.sysLoginLog.list\",\"id\":33,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 11:35:21', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (178, '菜单管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '154.9.225.83', '{\"select\":false,\"type\":2,\"parentId\":3,\"isHide\":0,\"sortValue\":1,\"param\":{},\"name\":\"分配角色\",\"perms\":\"bnt.sysUser.assignRole\",\"id\":41,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 11:38:14', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (179, '菜单管理', 'DELETE', 'com.atguigu.tingshu.system.controller.SysMenuController.remove()', 'DELETE', 'MANAGE', 'admin', '', '/admin/system/sysMenu/remove/41', '154.9.225.93', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 11:38:52', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (180, '菜单管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '154.9.225.93', '{\"select\":false,\"type\":2,\"parentId\":4,\"isHide\":0,\"sortValue\":1,\"param\":{},\"name\":\"分配权限\",\"perms\":\"bnt.sysRole.assignAuthority\",\"id\":42,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 11:40:30', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (181, '菜单管理', 'DELETE', 'com.atguigu.tingshu.system.controller.SysMenuController.remove()', 'DELETE', 'MANAGE', 'admin', '', '/admin/system/sysMenu/remove/19', '154.9.225.93', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 11:43:16', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (182, '菜单管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '154.9.225.93', '{\"select\":false,\"type\":2,\"parentId\":4,\"isHide\":0,\"sortValue\":1,\"param\":{},\"name\":\"测试\",\"perms\":\"测试\",\"id\":43,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 11:44:00', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (183, '菜单管理', 'DELETE', 'com.atguigu.tingshu.system.controller.SysMenuController.remove()', 'DELETE', 'MANAGE', 'admin', '', '/admin/system/sysMenu/remove/43', '154.9.225.93', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 11:44:42', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (184, '菜单管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '154.9.225.93', '{\"select\":false,\"type\":2,\"parentId\":4,\"isHide\":0,\"sortValue\":1,\"param\":{},\"name\":\"分配测试\",\"perms\":\"bnt.sysRole.demo\",\"id\":44,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 11:45:01', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (185, '菜单管理', 'DELETE', 'com.atguigu.tingshu.system.controller.SysMenuController.remove()', 'DELETE', 'MANAGE', 'admin', '', '/admin/system/sysMenu/remove/44', '154.9.225.83', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 11:45:11', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (186, '菜单管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '154.9.225.83', '{\"select\":false,\"icon\":\"Film\",\"type\":0,\"parentId\":0,\"isHide\":0,\"path\":\"/album/albumList\",\"sortValue\":1,\"param\":{},\"name\":\"专辑管理\",\"id\":45,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 13:59:44', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (187, '菜单管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '154.9.225.93', '{\"select\":false,\"icon\":\"List\",\"type\":1,\"parentId\":45,\"isHide\":0,\"path\":\"/album/albumList\",\"sortValue\":1,\"component\":\"/album/albumList/albumList\",\"param\":{},\"name\":\"专辑列表\",\"id\":46,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:01:32', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (188, '菜单管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '154.9.225.83', '{\"select\":false,\"type\":2,\"parentId\":46,\"isHide\":0,\"path\":\"/album/showAlbumDetails\",\"sortValue\":1,\"component\":\"/album/albumList/showAlbumDetails\",\"param\":{},\"name\":\"查看详情\",\"perms\":\"bnt.sysUser.viewDetail\",\"id\":47,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:03:35', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (189, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.93', '{\"select\":false,\"type\":2,\"parentId\":46,\"isHide\":0,\"path\":\"/album/showAlbumDetails\",\"sortValue\":1,\"component\":\"/album/albumList/showAlbumDetails\",\"children\":[],\"createTime\":1685513015000,\"param\":{},\"name\":\"查看详情\",\"perms\":\"bnt.album.viewDetail\",\"id\":47,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:07:52', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (190, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.93', '{\"select\":false,\"icon\":\"Document\",\"type\":1,\"parentId\":46,\"isHide\":1,\"path\":\"/album/showAlbumDetails\",\"sortValue\":1,\"component\":\"/album/albumList/showAlbumDetails\",\"activeMenu\":\"/album/albumList\",\"children\":[],\"createTime\":1685513015000,\"param\":{},\"name\":\"专辑详情\",\"perms\":\"\",\"id\":47,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:11:42', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (191, '菜单管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '154.9.225.93', '{\"select\":false,\"type\":2,\"parentId\":46,\"isHide\":0,\"sortValue\":1,\"param\":{},\"name\":\"查看专辑详情\",\"perms\":\"bnt.sysUser.viewDetail\",\"id\":48,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:13:22', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (192, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"type\":2,\"parentId\":46,\"isHide\":0,\"path\":\"/album/showAlbumDetails\",\"sortValue\":3,\"component\":\"/album/albumList/showAlbumDetails\",\"children\":[],\"createTime\":1685513015000,\"param\":{},\"name\":\"查看详情1\",\"perms\":\"bnt.album.viewDetail1\",\"id\":47,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:16:47', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (193, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.93', '{\"select\":false,\"icon\":\"Document\",\"type\":2,\"parentId\":46,\"isHide\":0,\"path\":\"/album/showAlbumDetails\",\"sortValue\":3,\"component\":\"/album/albumList/showAlbumDetails\",\"activeMenu\":\"/album/albumList\",\"children\":[],\"createTime\":1685513015000,\"param\":{},\"name\":\"查看详情1\",\"perms\":\"bnt.album.viewDetail1\",\"id\":47,\"status\":0}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:20:14', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (194, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"icon\":\"Document\",\"type\":2,\"parentId\":46,\"isHide\":1,\"path\":\"/album/showAlbumDetails\",\"sortValue\":3,\"component\":\"/album/albumList/showAlbumDetails\",\"activeMenu\":\"/album/albumList\",\"children\":[],\"createTime\":1685513015000,\"param\":{},\"name\":\"查看详情1\",\"perms\":\"bnt.album.viewDetail1\",\"id\":47,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:20:23', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (195, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"icon\":\"Document\",\"type\":2,\"parentId\":46,\"isHide\":0,\"path\":\"/album/showAlbumDetails\",\"sortValue\":3,\"component\":\"/album/albumList/showAlbumDetails\",\"activeMenu\":\"/album/albumList\",\"children\":[],\"createTime\":1685513015000,\"param\":{},\"name\":\"查看详情1\",\"perms\":\"bnt.album.viewDetail1\",\"id\":47,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:20:37', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (196, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.93', '{\"select\":false,\"icon\":\"Document\",\"type\":2,\"parentId\":46,\"isHide\":1,\"path\":\"/album/showAlbumDetails\",\"sortValue\":3,\"component\":\"/album/albumList/showAlbumDetails\",\"activeMenu\":\"/album/albumList\",\"children\":[],\"createTime\":1685513015000,\"param\":{},\"name\":\"专辑详情\",\"perms\":\"bnt.album.viewDetail\",\"id\":47,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:21:54', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (197, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.93', '{\"select\":false,\"icon\":\"Document\",\"type\":2,\"parentId\":46,\"isHide\":0,\"path\":\"/album/showAlbumDetails\",\"sortValue\":3,\"component\":\"/album/albumList/showAlbumDetails\",\"activeMenu\":\"/album/albumList\",\"children\":[],\"createTime\":1685513015000,\"param\":{},\"name\":\"专辑详情\",\"perms\":\"bnt.album.viewDetail\",\"id\":47,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:22:28', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (198, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"icon\":\"Document\",\"type\":2,\"parentId\":46,\"isHide\":1,\"path\":\"/album/showAlbumDetails\",\"sortValue\":3,\"component\":\"/album/albumList/showAlbumDetails\",\"activeMenu\":\"/album/albumList\",\"children\":[],\"createTime\":1685513015000,\"param\":{},\"name\":\"专辑详情\",\"perms\":\"bnt.album.viewDetail\",\"id\":47,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:23:04', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (199, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"icon\":\"Document\",\"type\":2,\"parentId\":46,\"isHide\":1,\"path\":\"/album/showAlbumDetails\",\"sortValue\":3,\"component\":\"/album/albumList/showAlbumDetails\",\"activeMenu\":\"/album/albumList\",\"children\":[],\"createTime\":1685513015000,\"param\":{},\"name\":\"专辑详情\",\"perms\":\"bnt.album.viewDetail\",\"id\":47,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:23:07', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (200, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"icon\":\"Document\",\"type\":2,\"parentId\":46,\"isHide\":1,\"path\":\"/album/showAlbumDetails\",\"sortValue\":1,\"component\":\"/album/albumList/showAlbumDetails\",\"activeMenu\":\"/album/albumList\",\"children\":[],\"createTime\":1685513015000,\"param\":{},\"name\":\"专辑详情\",\"perms\":\"bnt.album.viewDetail\",\"id\":47,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:23:53', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (201, '菜单管理', 'DELETE', 'com.atguigu.tingshu.system.controller.SysMenuController.remove()', 'DELETE', 'MANAGE', 'admin', '', '/admin/system/sysMenu/remove/48', '154.9.225.83', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:25:01', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (202, '菜单管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '154.9.225.83', '{\"select\":false,\"type\":2,\"parentId\":46,\"isHide\":0,\"sortValue\":1,\"param\":{},\"name\":\"通过/不通过\",\"perms\":\"bnt.album.passAndNotPass\",\"id\":49,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:26:10', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (203, '菜单管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '154.9.225.83', '{\"select\":false,\"type\":0,\"parentId\":0,\"isHide\":0,\"path\":\"/order/orderList\",\"sortValue\":1,\"component\":\"/order/orderList/orderList\",\"param\":{},\"name\":\"订单管理\",\"id\":50,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:27:33', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (204, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"icon\":\"DocumentCopy\",\"type\":0,\"parentId\":0,\"isHide\":0,\"path\":\"/order/orderList\",\"sortValue\":1,\"component\":\"/order/orderList/orderList\",\"children\":[],\"createTime\":1685514453000,\"param\":{},\"name\":\"订单管理\",\"id\":50,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:43:25', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (205, '菜单管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '154.9.225.83', '{\"select\":false,\"icon\":\"List\",\"type\":1,\"parentId\":50,\"isHide\":0,\"path\":\"/order/orderList\",\"sortValue\":1,\"component\":\"/order/orderList/orderList\",\"param\":{},\"name\":\"订单列表\",\"id\":51,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:43:50', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (206, '菜单管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '154.9.225.83', '{\"select\":false,\"type\":2,\"parentId\":51,\"isHide\":1,\"path\":\"/order/showOrderDetails\",\"sortValue\":1,\"component\":\"/order/orderList/showOrderDetails\",\"param\":{},\"name\":\"订单详情\",\"perms\":\"bnt.order.viewOrderDetail\",\"id\":52,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:45:04', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (207, '菜单管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '154.9.225.93', '{\"select\":false,\"icon\":\"UserFilled\",\"type\":1,\"parentId\":0,\"isHide\":0,\"path\":\"/member/memberList\",\"sortValue\":1,\"component\":\"/member/memberList/memberList\",\"param\":{},\"name\":\"会员管理\",\"id\":53,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:46:13', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (208, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.93', '{\"select\":false,\"icon\":\"UserFilled\",\"type\":1,\"parentId\":0,\"isHide\":0,\"path\":\"/member/memberList\",\"sortValue\":1,\"component\":\"\",\"children\":[],\"createTime\":1685515573000,\"param\":{},\"name\":\"会员管理\",\"id\":53,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:46:37', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (209, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.93', '{\"select\":false,\"icon\":\"DocumentCopy\",\"type\":0,\"parentId\":0,\"isHide\":0,\"path\":\"/order/orderList\",\"sortValue\":1,\"component\":\"\",\"children\":[{\"select\":false,\"icon\":\"List\",\"type\":1,\"parentId\":50,\"isHide\":0,\"path\":\"/order/orderList\",\"sortValue\":1,\"component\":\"/order/orderList/orderList\",\"children\":[{\"select\":false,\"type\":2,\"parentId\":51,\"isHide\":1,\"path\":\"/order/showOrderDetails\",\"sortValue\":1,\"component\":\"/order/orderList/showOrderDetails\",\"children\":[],\"createTime\":1685515504000,\"param\":{},\"name\":\"订单详情\",\"perms\":\"bnt.order.viewOrderDetail\",\"id\":52,\"status\":1}],\"createTime\":1685515430000,\"param\":{},\"name\":\"订单列表\",\"id\":51,\"status\":1}],\"createTime\":1685514453000,\"param\":{},\"name\":\"订单管理\",\"id\":50,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:46:51', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (210, '菜单管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '154.9.225.83', '{\"select\":false,\"icon\":\"UserFilled\",\"type\":1,\"parentId\":53,\"isHide\":0,\"path\":\"/member/memberList\",\"sortValue\":1,\"component\":\"/member/memberList/memberList\",\"param\":{},\"name\":\"会员列表\",\"id\":54,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:47:31', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (211, '菜单管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '154.9.225.83', '{\"select\":false,\"icon\":\"Headset\",\"type\":1,\"parentId\":45,\"isHide\":0,\"path\":\"/album/trackList\",\"sortValue\":1,\"component\":\"/album/trackList/trackList\",\"param\":{},\"name\":\"声音管理\",\"id\":55,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:53:48', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (212, '菜单管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '154.9.225.93', '{\"select\":false,\"icon\":\"Headset\",\"type\":1,\"parentId\":55,\"isHide\":0,\"path\":\"/album/trackList\",\"sortValue\":1,\"component\":\"/album/trackList/trackList\",\"param\":{},\"name\":\"声音列表\",\"id\":56,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:54:17', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (213, '菜单管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '154.9.225.83', '{\"select\":false,\"type\":2,\"parentId\":55,\"isHide\":1,\"path\":\"/album/showTrackDetails\",\"sortValue\":1,\"component\":\"/album/trackList/showTrackDetails\",\"activeMenu\":\"/album/trackList\",\"param\":{},\"name\":\"声音详情\",\"perms\":\"bnt.track.viewTrackDetail\",\"id\":57,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:55:53', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (214, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"icon\":\"Headset\",\"type\":0,\"parentId\":45,\"isHide\":0,\"path\":\"/album/trackList\",\"sortValue\":1,\"component\":\"/album/trackList/trackList\",\"children\":[{\"select\":false,\"icon\":\"Headset\",\"type\":1,\"parentId\":55,\"isHide\":0,\"path\":\"/album/trackList\",\"sortValue\":1,\"component\":\"/album/trackList/trackList\",\"children\":[],\"createTime\":1685516056000,\"param\":{},\"name\":\"声音列表\",\"id\":56,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":55,\"isHide\":1,\"path\":\"/album/showTrackDetails\",\"sortValue\":1,\"component\":\"/album/trackList/showTrackDetails\",\"activeMenu\":\"/album/trackList\",\"children\":[],\"createTime\":1685516153000,\"param\":{},\"name\":\"声音详情\",\"perms\":\"bnt.track.viewTrackDetail\",\"id\":57,\"status\":1}],\"createTime\":1685516028000,\"param\":{},\"name\":\"声音管理\",\"id\":55,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:57:43', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (215, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.93', '{\"select\":false,\"icon\":\"UserFilled\",\"type\":0,\"parentId\":0,\"isHide\":0,\"path\":\"/member/memberList\",\"sortValue\":1,\"component\":\"\",\"children\":[{\"select\":false,\"icon\":\"UserFilled\",\"type\":1,\"parentId\":53,\"isHide\":0,\"path\":\"/member/memberList\",\"sortValue\":1,\"component\":\"/member/memberList/memberList\",\"children\":[],\"createTime\":1685515651000,\"param\":{},\"name\":\"会员列表\",\"id\":54,\"status\":1}],\"createTime\":1685515573000,\"param\":{},\"name\":\"会员管理\",\"id\":53,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:58:18', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (216, '菜单管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '154.9.225.83', '{\"select\":false,\"type\":1,\"parentId\":45,\"isHide\":0,\"path\":\"/album/category\",\"sortValue\":1,\"component\":\"/album/category/category\",\"param\":{},\"name\":\"分类管理\",\"id\":58,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:59:23', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (217, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.93', '{\"select\":false,\"icon\":\"Menu\",\"type\":1,\"parentId\":45,\"isHide\":0,\"path\":\"/album/category\",\"sortValue\":1,\"component\":\"/album/category/category\",\"children\":[],\"createTime\":1685516363000,\"param\":{},\"name\":\"分类管理\",\"id\":58,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 14:59:56', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (218, '菜单管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '154.9.225.93', '{\"select\":false,\"icon\":\"Grid\",\"type\":1,\"parentId\":45,\"isHide\":0,\"path\":\"/album/categoryAttribute\",\"sortValue\":1,\"component\":\"/album/categoryAttribute/categoryAttribute\",\"param\":{},\"name\":\"分类属性管理\",\"id\":59,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 15:00:27', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (219, '用户管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysRoleController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysRole/doAssign', '154.9.225.83', '{\"roleIdList\":[],\"userId\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 16:01:33', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (220, '用户管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysRoleController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysRole/doAssign', '154.9.225.83', '{\"roleIdList\":[1,2],\"userId\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 16:01:47', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (221, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.93', '{\"select\":false,\"type\":2,\"parentId\":4,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1685504430000,\"param\":{},\"name\":\"分配权限\",\"perms\":\"bnt.sysRole.assignAuth\",\"id\":42,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 16:38:33', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (222, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.93', '{\"select\":false,\"type\":2,\"parentId\":4,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1685504430000,\"param\":{},\"name\":\"分配权限\",\"perms\":\"bnt.sysRole.assignAuth\",\"id\":42,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 16:52:43', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (223, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '154.9.225.93', '{\"roleId\":1,\"menuIdList\":[2,3,6,7,8,9,41,4,10,11,12,13,42,5,14,15,16,17,20,21,24,25,26,22,23,27,28,29,34,30,31,32,33,45,46,47,49,55,56,57,58,59,50,51,52,53,54]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 17:16:40', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (224, '用户管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysUserController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysUser/save', '154.9.225.93', '{\"deptId\":1,\"postId\":9,\"password\":\"96e79218965eb72c92a549dd5a330112\",\"param\":{},\"phone\":\"12345678910\",\"name\":\"ceshiyonghu\",\"id\":6,\"username\":\"ceshiyonghu\"}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 18:01:06', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (225, '用户管理', 'STATUS', 'com.atguigu.tingshu.system.controller.SysUserController.updateStatus()', 'GET', 'MANAGE', 'admin', '', '/admin/system/sysUser/updateStatus/6/0', '154.9.225.93', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 18:01:09', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (226, '用户管理', 'STATUS', 'com.atguigu.tingshu.system.controller.SysUserController.updateStatus()', 'GET', 'MANAGE', 'admin', '', '/admin/system/sysUser/updateStatus/6/1', '154.9.225.83', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 18:01:18', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (227, '用户管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysUserController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysUser/save', '154.9.225.83', '{\"deptId\":1,\"postId\":5,\"password\":\"770560b3c259df2ebc3fbfa2db47bdc7\",\"param\":{},\"phone\":\"123456+78910\",\"name\":\"ceshiyong\",\"status\":1,\"username\":\"ceshiyong\"}', '', 0, '\n### Error updating database.  Cause: com.mysql.jdbc.MysqlDataTruncation: Data truncation: Data too long for column \'phone\' at row 1\n### The error may exist in com/atguigu/tingshu/system/mapper/SysUserMapper.java (best guess)\n### The error may involve com.atguigu.tingshu.system.mapper.SysUserMapper.insert-Inline\n### The error occurred while setting parameters\n### SQL: INSERT INTO sys_user  ( username, password, name, phone,  dept_id, post_id,  status )  VALUES  ( ?, ?, ?, ?,  ?, ?,  ? )\n### Cause: com.mysql.jdbc.MysqlDataTruncation: Data truncation: Data too long for column \'phone\' at row 1\n; Data truncation: Data too long for column \'phone\' at row 1', NULL, '2023-05-31 18:06:18', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (228, '用户管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysUserController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysUser/save', '154.9.225.83', '{\"deptId\":1,\"postId\":5,\"password\":\"770560b3c259df2ebc3fbfa2db47bdc7\",\"param\":{},\"phone\":\"123456+78910\",\"name\":\"ceshiyong\",\"status\":1,\"username\":\"ceshiyong\"}', '', 0, '\n### Error updating database.  Cause: com.mysql.jdbc.MysqlDataTruncation: Data truncation: Data too long for column \'phone\' at row 1\n### The error may exist in com/atguigu/tingshu/system/mapper/SysUserMapper.java (best guess)\n### The error may involve com.atguigu.tingshu.system.mapper.SysUserMapper.insert-Inline\n### The error occurred while setting parameters\n### SQL: INSERT INTO sys_user  ( username, password, name, phone,  dept_id, post_id,  status )  VALUES  ( ?, ?, ?, ?,  ?, ?,  ? )\n### Cause: com.mysql.jdbc.MysqlDataTruncation: Data truncation: Data too long for column \'phone\' at row 1\n; Data truncation: Data too long for column \'phone\' at row 1', NULL, '2023-05-31 18:06:21', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (229, '用户管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysUserController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysUser/save', '154.9.225.93', '{\"deptId\":1,\"postId\":5,\"password\":\"770560b3c259df2ebc3fbfa2db47bdc7\",\"param\":{},\"phone\":\"123456+78910\",\"name\":\"ceshiyong\",\"status\":1,\"username\":\"ceshiyong\"}', '', 0, '\n### Error updating database.  Cause: com.mysql.jdbc.MysqlDataTruncation: Data truncation: Data too long for column \'phone\' at row 1\n### The error may exist in com/atguigu/tingshu/system/mapper/SysUserMapper.java (best guess)\n### The error may involve com.atguigu.tingshu.system.mapper.SysUserMapper.insert-Inline\n### The error occurred while setting parameters\n### SQL: INSERT INTO sys_user  ( username, password, name, phone,  dept_id, post_id,  status )  VALUES  ( ?, ?, ?, ?,  ?, ?,  ? )\n### Cause: com.mysql.jdbc.MysqlDataTruncation: Data truncation: Data too long for column \'phone\' at row 1\n; Data truncation: Data too long for column \'phone\' at row 1', NULL, '2023-05-31 18:06:24', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (230, '用户管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysRoleController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysRole/doAssign', '154.9.225.83', '{\"roleIdList\":[2],\"userId\":6}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 18:06:57', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (231, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '154.9.225.93', '{\"roleId\":2,\"menuIdList\":[6,7,9,41,10,11,13,42,5,14,15,16,17,20,21,24,25,26,22,23,27,28,29,34,30,31,32,33]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 18:07:34', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (232, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '154.9.225.93', '{\"roleId\":2,\"menuIdList\":[6,7,9,41,10,11,13,42,5,14,15,16,17,20,21,24,25,26,22,23,27,28,29,34,30,31,32,33,45,46,47,49,55,56,57,58,59,50,51,52]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 18:08:12', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (233, '角色管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysRoleController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysRole/save', '154.9.225.93', '{\"param\":{},\"roleCode\":\"ceshi\",\"roleName\":\"测试角色\",\"id\":12}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 18:09:23', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (234, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '154.9.225.83', '{\"roleId\":12,\"menuIdList\":[6,7,9,41,10,11,13,42,5,14,15,16,17,20,21,24,25,26,22,23,27,28,29,34,30,31,32,33]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 18:09:41', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (235, '用户管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysRoleController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysRole/doAssign', '154.9.225.93', '{\"roleIdList\":[12],\"userId\":6}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 18:09:53', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (236, '用户管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysRoleController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysRole/doAssign', '154.9.225.83', '{\"roleIdList\":[12,2],\"userId\":6}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 18:10:45', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (237, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '154.9.225.93', '{\"roleId\":2,\"menuIdList\":[6,7,9,41,10,11,13,42,5,14,15,16,17,20,21,24,25,26,22,23,27,28,29,34,30,31,32,33,45,46,47,49,55,56,57,58,59]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 18:13:23', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (238, '菜单管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '154.9.225.83', '{\"select\":false,\"type\":2,\"parentId\":51,\"isHide\":0,\"sortValue\":1,\"param\":{},\"name\":\"ces\",\"perms\":\"ces\",\"id\":60,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 18:15:44', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (239, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '154.9.225.83', '{\"roleId\":2,\"menuIdList\":[6,7,9,41,10,11,13,42,5,14,15,16,17,20,21,24,25,26,22,23,27,28,29,34,30,31,32,33,45,46,47,49,55,56,57,58,59,60]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 18:15:55', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (240, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.93', '{\"select\":false,\"icon\":\"List\",\"type\":0,\"parentId\":50,\"isHide\":0,\"path\":\"/order/orderList\",\"sortValue\":1,\"component\":\"/order/orderList/orderList\",\"children\":[{\"select\":false,\"type\":2,\"parentId\":51,\"isHide\":1,\"path\":\"/order/showOrderDetails\",\"sortValue\":1,\"component\":\"/order/orderList/showOrderDetails\",\"children\":[],\"createTime\":1685515504000,\"param\":{},\"name\":\"订单详情\",\"perms\":\"bnt.order.viewOrderDetail\",\"id\":52,\"status\":1},{\"select\":false,\"type\":2,\"parentId\":51,\"isHide\":0,\"sortValue\":1,\"children\":[],\"createTime\":1685528144000,\"param\":{},\"name\":\"ces\",\"perms\":\"ces\",\"id\":60,\"status\":1}],\"createTime\":1685515430000,\"param\":{},\"name\":\"订单列表\",\"id\":51,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 18:18:32', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (241, '菜单管理', 'DELETE', 'com.atguigu.tingshu.system.controller.SysMenuController.remove()', 'DELETE', 'MANAGE', 'admin', '', '/admin/system/sysMenu/remove/60', '154.9.225.83', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 18:39:38', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (242, '菜单管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '154.9.225.93', '{\"select\":false,\"type\":2,\"parentId\":56,\"isHide\":0,\"sortValue\":1,\"component\":\"\",\"activeMenu\":\"\",\"param\":{},\"name\":\"通过不通过\",\"perms\":\"bnt.track.passAndNotPass\",\"id\":61,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 19:13:21', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (243, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"type\":2,\"parentId\":56,\"isHide\":0,\"sortValue\":1,\"component\":\"\",\"activeMenu\":\"\",\"children\":[],\"createTime\":1685531601000,\"param\":{},\"name\":\"通过/不通过\",\"perms\":\"bnt.track.passAndNotPass\",\"id\":61,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 19:13:52', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (244, '菜单管理', 'INSERT', 'com.atguigu.tingshu.system.controller.SysMenuController.save()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/save', '154.9.225.93', '{\"select\":false,\"type\":2,\"parentId\":56,\"isHide\":1,\"path\":\"/album/showTrackDetails\",\"sortValue\":1,\"component\":\"/album/trackList/showTrackDetails\",\"activeMenu\":\"/album/trackList\",\"param\":{},\"name\":\"声音详情\",\"perms\":\"bnt.track.viewTrackDetail\",\"id\":62,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 19:14:42', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (245, '菜单管理', 'DELETE', 'com.atguigu.tingshu.system.controller.SysMenuController.remove()', 'DELETE', 'MANAGE', 'admin', '', '/admin/system/sysMenu/remove/57', '154.9.225.93', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 19:14:51', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (246, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '154.9.225.83', '{\"roleId\":12,\"menuIdList\":[6,7,9,41,10,11,13,42,5,14,15,16,17,20,21,24,25,26,22,23,27,28,29,34,30,31,32,33,46,47,49,62]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 19:20:07', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (247, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '154.9.225.83', '{\"roleId\":12,\"menuIdList\":[47,45,46]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 19:32:59', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (248, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '154.9.225.83', '{\"roleId\":12,\"menuIdList\":[45,46,47]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-05-31 19:58:09', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (249, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.93', '{\"select\":false,\"icon\":\"UserFilled\",\"type\":0,\"parentId\":0,\"isHide\":1,\"path\":\"/member/memberList\",\"sortValue\":1,\"component\":\"\",\"children\":[{\"select\":false,\"icon\":\"UserFilled\",\"type\":1,\"parentId\":53,\"isHide\":0,\"path\":\"/member/memberList\",\"sortValue\":1,\"component\":\"/member/memberList/memberList\",\"children\":[],\"createTime\":1685515651000,\"param\":{},\"name\":\"会员列表\",\"id\":54,\"status\":1}],\"createTime\":1685515573000,\"param\":{},\"name\":\"会员管理\",\"id\":53,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-06-03 18:14:43', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (250, '菜单管理', 'UPDATE', 'com.atguigu.tingshu.system.controller.SysMenuController.updateById()', 'PUT', 'MANAGE', 'admin', '', '/admin/system/sysMenu/update', '154.9.225.83', '{\"select\":false,\"icon\":\"UserFilled\",\"type\":0,\"parentId\":0,\"isHide\":0,\"path\":\"/member/memberList\",\"sortValue\":1,\"component\":\"\",\"children\":[{\"select\":false,\"icon\":\"UserFilled\",\"type\":1,\"parentId\":53,\"isHide\":0,\"path\":\"/member/memberList\",\"sortValue\":1,\"component\":\"/member/memberList/memberList\",\"children\":[],\"createTime\":1685515651000,\"param\":{},\"name\":\"会员列表\",\"id\":54,\"status\":1}],\"createTime\":1685515573000,\"param\":{},\"name\":\"会员管理\",\"id\":53,\"status\":1}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-06-03 18:14:58', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (251, '用户管理', 'STATUS', 'com.atguigu.tingshu.system.controller.SysUserController.updateStatus()', 'GET', 'MANAGE', 'admin', '', '/admin/system/sysUser/updateStatus/6/0', '1.203.110.148', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-06-06 15:48:57', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (252, '用户管理', 'STATUS', 'com.atguigu.tingshu.system.controller.SysUserController.updateStatus()', 'GET', 'MANAGE', 'admin', '', '/admin/system/sysUser/updateStatus/6/1', '1.203.110.148', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-06-06 15:48:59', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (253, '部门管理', 'STATUS', 'com.atguigu.tingshu.system.controller.SysDeptController.updateStatus()', 'GET', 'MANAGE', 'admin', '', '/admin/system/sysDept/updateStatus/1/1', '1.203.110.148', '', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-06-06 15:49:40', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (254, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '219.143.132.52', '{\"roleId\":2,\"menuIdList\":[2,3,6,7,8,9,41,4,10,11,12,13,42,5,14,15,16,17,20,21,24,25,26,22,23,27,28,29,34,30,31,32,33,45,46,47,49,55,56,58,59]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-07-17 14:13:06', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (255, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '219.143.132.52', '{\"roleId\":12,\"menuIdList\":[2,3,6,7,8,9,41,4,10,11,12,13,42,5,14,15,16,17,20,21,24,25,26,22,23,27,28,29,34,30,31,32,33,45,46,47,49,55,56,61,62,58,59]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-07-17 14:13:15', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (256, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '219.143.132.52', '{\"roleId\":0,\"menuIdList\":[]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-07-18 09:01:30', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (257, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '219.143.132.52', '{\"roleId\":12,\"menuIdList\":[45,46,47,49,55,56,61,62,58,59]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-07-18 09:30:56', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (258, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '219.143.132.52', '{\"roleId\":12,\"menuIdList\":[6,45,46,47,49,55,56,61,62,58,59,2,3]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-07-18 09:34:17', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (259, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '219.143.132.52', '{\"roleId\":12,\"menuIdList\":[45,46,47,49,55,56,61,62,58,59]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-07-18 09:35:17', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (260, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '219.143.132.52', '{\"roleId\":12,\"menuIdList\":[6,45,46,47,49,55,56,61,62,58,59,2,3]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-07-18 09:35:26', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (261, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '219.143.132.52', '{\"roleId\":12,\"menuIdList\":[7,8,9,41,11,12,13,42,5,14,15,16,17,20,21,24,25,26,22,23,27,28,29,34,30,31,32,33,2,3,4]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-07-18 09:38:37', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (262, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '219.143.132.52', '{\"roleId\":12,\"menuIdList\":[]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-07-18 09:45:00', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (263, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '219.143.132.52', '{\"roleId\":12,\"menuIdList\":[6,2,3]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-07-18 09:45:06', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (264, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '219.143.132.52', '{\"roleId\":12,\"menuIdList\":[6,7,2,3]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-07-18 10:45:14', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (265, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '219.143.132.52', '{\"roleId\":12,\"menuIdList\":[]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-07-18 10:45:19', NULL, 0);
INSERT INTO `sys_oper_log` VALUES (266, '角色管理', 'ASSGIN', 'com.atguigu.tingshu.system.controller.SysMenuController.doAssign()', 'POST', 'MANAGE', 'admin', '', '/admin/system/sysMenu/doAssign', '219.143.132.52', '{\"roleId\":12,\"menuIdList\":[6,2,3]}', '{\"code\":200,\"message\":\"成功\"}', 1, '', NULL, '2023-07-18 10:45:23', NULL, 0);

-- ----------------------------
-- Table structure for sys_post
-- ----------------------------
DROP TABLE IF EXISTS `sys_post`;
CREATE TABLE `sys_post`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '岗位ID',
  `post_code` varchar(64) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci NOT NULL COMMENT '岗位编码',
  `name` varchar(50) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci NOT NULL DEFAULT '' COMMENT '岗位名称',
  `description` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci NOT NULL DEFAULT '' COMMENT '描述',
  `status` tinyint(1) NOT NULL DEFAULT 1 COMMENT '状态（1正常 0停用）',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `update_time` timestamp NULL DEFAULT NULL ON UPDATE CURRENT_TIMESTAMP,
  `is_deleted` tinyint NOT NULL DEFAULT 0 COMMENT '删除标记（0:不可用 1:可用）',
  PRIMARY KEY (`id`) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 10 CHARACTER SET = utf8mb3 COLLATE = utf8mb3_general_ci COMMENT = '岗位信息表' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of sys_post
-- ----------------------------
INSERT INTO `sys_post` VALUES (5, 'dsz', '董事长', '1', 1, '2022-05-24 10:33:53', NULL, 0);
INSERT INTO `sys_post` VALUES (6, 'zjl', '总经理', '2', 1, '2022-05-24 10:34:08', NULL, 0);
INSERT INTO `sys_post` VALUES (7, 'wz', '网咨', '', 1, '2023-04-21 11:23:41', '2023-04-21 11:23:41', 0);
INSERT INTO `sys_post` VALUES (8, 'yyzj', '运营总监', '', 1, '2022-06-08 17:14:21', '2023-05-27 10:20:20', 0);
INSERT INTO `sys_post` VALUES (9, '测试1', '测试1', '', 1, '2023-05-27 10:26:04', '2023-05-27 10:26:32', 0);

-- ----------------------------
-- Table structure for sys_role
-- ----------------------------
DROP TABLE IF EXISTS `sys_role`;
CREATE TABLE `sys_role`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '角色id',
  `role_name` varchar(20) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci NOT NULL DEFAULT '' COMMENT '角色名称',
  `role_code` varchar(20) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci NULL DEFAULT NULL COMMENT '角色编码',
  `description` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci NULL DEFAULT NULL COMMENT '描述',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `is_deleted` tinyint NOT NULL DEFAULT 0 COMMENT '删除标记（0:不可用 1:可用）',
  PRIMARY KEY (`id`) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 13 CHARACTER SET = utf8mb3 COLLATE = utf8mb3_general_ci COMMENT = '角色' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of sys_role
-- ----------------------------
INSERT INTO `sys_role` VALUES (1, '系统管理员', 'SYSTEM', '系统管理员', '2021-05-31 18:09:18', '2022-06-08 09:21:10', 0);
INSERT INTO `sys_role` VALUES (2, '普通管理员', 'COMMON', '普通管理员', '2021-06-01 08:38:40', '2022-02-24 10:42:46', 0);
INSERT INTO `sys_role` VALUES (3, '用户管理员', 'yhgly', NULL, '2022-06-08 17:39:04', '2023-05-26 11:24:00', 1);
INSERT INTO `sys_role` VALUES (9, '测试2', 'ces2', NULL, '2023-05-26 11:20:19', '2023-05-26 11:20:32', 1);
INSERT INTO `sys_role` VALUES (10, '测试', '1', NULL, '2023-05-26 11:24:18', '2023-05-26 11:24:25', 1);
INSERT INTO `sys_role` VALUES (11, '测试', '1', NULL, '2023-05-26 11:24:33', '2023-05-26 11:24:41', 1);
INSERT INTO `sys_role` VALUES (12, '测试角色', 'ceshi', NULL, '2023-05-31 18:09:22', '2023-05-31 18:09:22', 0);

-- ----------------------------
-- Table structure for sys_role_menu
-- ----------------------------
DROP TABLE IF EXISTS `sys_role_menu`;
CREATE TABLE `sys_role_menu`  (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `role_id` bigint NOT NULL DEFAULT 0,
  `menu_id` bigint NOT NULL DEFAULT 0,
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `is_deleted` tinyint NOT NULL DEFAULT 0 COMMENT '删除标记（0:不可用 1:可用）',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_role_id`(`role_id` ASC) USING BTREE,
  INDEX `idx_menu_id`(`menu_id` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 709 CHARACTER SET = utf8mb3 COLLATE = utf8mb3_general_ci COMMENT = '角色菜单' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of sys_role_menu
-- ----------------------------
INSERT INTO `sys_role_menu` VALUES (1, 3, 2, '2023-04-21 11:25:58', '2023-05-26 11:04:52', 1);
INSERT INTO `sys_role_menu` VALUES (2, 3, 3, '2023-04-21 11:26:03', '2023-05-26 11:04:52', 1);
INSERT INTO `sys_role_menu` VALUES (3, 3, 6, '2023-04-21 11:26:10', '2023-05-26 11:04:52', 1);
INSERT INTO `sys_role_menu` VALUES (4, 3, 2, '2023-05-26 11:04:52', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (5, 3, 3, '2023-05-26 11:04:52', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (6, 3, 6, '2023-05-26 11:04:52', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (7, 3, 7, '2023-05-26 11:04:52', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (8, 3, 8, '2023-05-26 11:04:52', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (9, 3, 9, '2023-05-26 11:04:52', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (10, 3, 18, '2023-05-26 11:04:53', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (11, 3, 4, '2023-05-26 11:04:53', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (12, 3, 10, '2023-05-26 11:04:53', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (13, 3, 11, '2023-05-26 11:04:53', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (14, 3, 12, '2023-05-26 11:04:53', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (15, 3, 13, '2023-05-26 11:04:53', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (16, 3, 19, '2023-05-26 11:04:53', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (17, 3, 5, '2023-05-26 11:04:53', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (18, 3, 14, '2023-05-26 11:04:53', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (19, 3, 15, '2023-05-26 11:04:53', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (20, 3, 16, '2023-05-26 11:04:53', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (21, 3, 17, '2023-05-26 11:04:53', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (22, 3, 20, '2023-05-26 11:04:53', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (23, 3, 21, '2023-05-26 11:04:53', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (24, 3, 24, '2023-05-26 11:04:53', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (25, 3, 25, '2023-05-26 11:04:53', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (26, 3, 26, '2023-05-26 11:04:53', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (27, 3, 22, '2023-05-26 11:04:53', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (28, 3, 23, '2023-05-26 11:04:54', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (29, 3, 27, '2023-05-26 11:04:54', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (30, 3, 28, '2023-05-26 11:04:54', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (31, 3, 29, '2023-05-26 11:04:54', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (32, 3, 34, '2023-05-26 11:04:54', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (33, 3, 30, '2023-05-26 11:04:54', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (34, 3, 31, '2023-05-26 11:04:54', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (35, 3, 32, '2023-05-26 11:04:54', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (36, 3, 33, '2023-05-26 11:04:54', '2023-05-26 11:05:01', 1);
INSERT INTO `sys_role_menu` VALUES (37, 3, 2, '2023-05-26 11:05:01', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (38, 3, 3, '2023-05-26 11:05:01', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (39, 3, 6, '2023-05-26 11:05:01', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (40, 3, 7, '2023-05-26 11:05:01', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (41, 3, 8, '2023-05-26 11:05:01', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (42, 3, 9, '2023-05-26 11:05:02', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (43, 3, 18, '2023-05-26 11:05:02', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (44, 3, 4, '2023-05-26 11:05:02', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (45, 3, 10, '2023-05-26 11:05:02', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (46, 3, 11, '2023-05-26 11:05:02', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (47, 3, 12, '2023-05-26 11:05:02', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (48, 3, 13, '2023-05-26 11:05:02', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (49, 3, 19, '2023-05-26 11:05:02', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (50, 3, 5, '2023-05-26 11:05:02', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (51, 3, 14, '2023-05-26 11:05:02', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (52, 3, 15, '2023-05-26 11:05:02', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (53, 3, 16, '2023-05-26 11:05:02', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (54, 3, 17, '2023-05-26 11:05:02', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (55, 3, 20, '2023-05-26 11:05:02', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (56, 3, 21, '2023-05-26 11:05:02', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (57, 3, 24, '2023-05-26 11:05:02', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (58, 3, 25, '2023-05-26 11:05:02', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (59, 3, 26, '2023-05-26 11:05:02', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (60, 3, 22, '2023-05-26 11:05:03', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (61, 3, 23, '2023-05-26 11:05:03', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (62, 3, 27, '2023-05-26 11:05:03', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (63, 3, 28, '2023-05-26 11:05:03', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (64, 3, 29, '2023-05-26 11:05:03', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (65, 3, 34, '2023-05-26 11:05:03', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (66, 3, 30, '2023-05-26 11:05:03', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (67, 3, 31, '2023-05-26 11:05:03', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (68, 3, 32, '2023-05-26 11:05:03', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (69, 3, 33, '2023-05-26 11:05:03', '2023-05-26 11:05:43', 1);
INSERT INTO `sys_role_menu` VALUES (70, 3, 2, '2023-05-26 11:05:43', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (71, 3, 3, '2023-05-26 11:05:43', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (72, 3, 6, '2023-05-26 11:05:43', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (73, 3, 7, '2023-05-26 11:05:43', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (74, 3, 8, '2023-05-26 11:05:43', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (75, 3, 9, '2023-05-26 11:05:43', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (76, 3, 18, '2023-05-26 11:05:43', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (77, 3, 4, '2023-05-26 11:05:43', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (78, 3, 10, '2023-05-26 11:05:43', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (79, 3, 11, '2023-05-26 11:05:43', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (80, 3, 12, '2023-05-26 11:05:43', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (81, 3, 13, '2023-05-26 11:05:43', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (82, 3, 19, '2023-05-26 11:05:43', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (83, 3, 5, '2023-05-26 11:05:43', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (84, 3, 14, '2023-05-26 11:05:43', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (85, 3, 15, '2023-05-26 11:05:43', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (86, 3, 16, '2023-05-26 11:05:44', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (87, 3, 17, '2023-05-26 11:05:44', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (88, 3, 20, '2023-05-26 11:05:44', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (89, 3, 21, '2023-05-26 11:05:44', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (90, 3, 24, '2023-05-26 11:05:44', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (91, 3, 25, '2023-05-26 11:05:44', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (92, 3, 26, '2023-05-26 11:05:44', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (93, 3, 22, '2023-05-26 11:05:44', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (94, 3, 23, '2023-05-26 11:05:44', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (95, 3, 27, '2023-05-26 11:05:44', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (96, 3, 28, '2023-05-26 11:05:44', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (97, 3, 29, '2023-05-26 11:05:44', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (98, 3, 34, '2023-05-26 11:05:44', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (99, 3, 30, '2023-05-26 11:05:44', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (100, 3, 31, '2023-05-26 11:05:44', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (101, 3, 32, '2023-05-26 11:05:44', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (102, 3, 33, '2023-05-26 11:05:44', '2023-05-26 11:05:51', 1);
INSERT INTO `sys_role_menu` VALUES (103, 3, 3, '2023-05-26 11:05:51', '2023-05-26 11:05:57', 1);
INSERT INTO `sys_role_menu` VALUES (104, 3, 6, '2023-05-26 11:05:51', '2023-05-26 11:05:57', 1);
INSERT INTO `sys_role_menu` VALUES (105, 3, 7, '2023-05-26 11:05:51', '2023-05-26 11:05:57', 1);
INSERT INTO `sys_role_menu` VALUES (106, 3, 8, '2023-05-26 11:05:51', '2023-05-26 11:05:57', 1);
INSERT INTO `sys_role_menu` VALUES (107, 3, 9, '2023-05-26 11:05:51', '2023-05-26 11:05:57', 1);
INSERT INTO `sys_role_menu` VALUES (108, 3, 18, '2023-05-26 11:05:51', '2023-05-26 11:05:57', 1);
INSERT INTO `sys_role_menu` VALUES (109, 3, 2, '2023-05-26 11:05:57', '2023-05-26 11:05:57', 0);
INSERT INTO `sys_role_menu` VALUES (110, 3, 3, '2023-05-26 11:05:58', '2023-05-26 11:05:58', 0);
INSERT INTO `sys_role_menu` VALUES (111, 3, 6, '2023-05-26 11:05:58', '2023-05-26 11:05:58', 0);
INSERT INTO `sys_role_menu` VALUES (112, 3, 7, '2023-05-26 11:05:58', '2023-05-26 11:05:58', 0);
INSERT INTO `sys_role_menu` VALUES (113, 3, 8, '2023-05-26 11:05:58', '2023-05-26 11:05:58', 0);
INSERT INTO `sys_role_menu` VALUES (114, 3, 9, '2023-05-26 11:05:58', '2023-05-26 11:05:58', 0);
INSERT INTO `sys_role_menu` VALUES (115, 3, 18, '2023-05-26 11:05:58', '2023-05-26 11:05:58', 0);
INSERT INTO `sys_role_menu` VALUES (116, 3, 4, '2023-05-26 11:05:58', '2023-05-26 11:05:58', 0);
INSERT INTO `sys_role_menu` VALUES (117, 3, 10, '2023-05-26 11:05:58', '2023-05-26 11:05:58', 0);
INSERT INTO `sys_role_menu` VALUES (118, 3, 11, '2023-05-26 11:05:58', '2023-05-26 11:05:58', 0);
INSERT INTO `sys_role_menu` VALUES (119, 3, 12, '2023-05-26 11:05:58', '2023-05-26 11:05:58', 0);
INSERT INTO `sys_role_menu` VALUES (120, 3, 13, '2023-05-26 11:05:58', '2023-05-26 11:05:58', 0);
INSERT INTO `sys_role_menu` VALUES (121, 3, 19, '2023-05-26 11:05:58', '2023-05-26 11:05:58', 0);
INSERT INTO `sys_role_menu` VALUES (122, 3, 5, '2023-05-26 11:05:58', '2023-05-26 11:05:58', 0);
INSERT INTO `sys_role_menu` VALUES (123, 3, 14, '2023-05-26 11:05:58', '2023-05-26 11:05:58', 0);
INSERT INTO `sys_role_menu` VALUES (124, 3, 15, '2023-05-26 11:05:58', '2023-05-26 11:05:58', 0);
INSERT INTO `sys_role_menu` VALUES (125, 3, 16, '2023-05-26 11:05:58', '2023-05-26 11:05:58', 0);
INSERT INTO `sys_role_menu` VALUES (126, 3, 17, '2023-05-26 11:05:58', '2023-05-26 11:05:58', 0);
INSERT INTO `sys_role_menu` VALUES (127, 3, 20, '2023-05-26 11:05:59', '2023-05-26 11:05:59', 0);
INSERT INTO `sys_role_menu` VALUES (128, 3, 21, '2023-05-26 11:05:59', '2023-05-26 11:05:59', 0);
INSERT INTO `sys_role_menu` VALUES (129, 3, 24, '2023-05-26 11:05:59', '2023-05-26 11:05:59', 0);
INSERT INTO `sys_role_menu` VALUES (130, 3, 25, '2023-05-26 11:05:59', '2023-05-26 11:05:59', 0);
INSERT INTO `sys_role_menu` VALUES (131, 3, 26, '2023-05-26 11:05:59', '2023-05-26 11:05:59', 0);
INSERT INTO `sys_role_menu` VALUES (132, 3, 22, '2023-05-26 11:05:59', '2023-05-26 11:05:59', 0);
INSERT INTO `sys_role_menu` VALUES (133, 3, 23, '2023-05-26 11:05:59', '2023-05-26 11:05:59', 0);
INSERT INTO `sys_role_menu` VALUES (134, 3, 27, '2023-05-26 11:05:59', '2023-05-26 11:05:59', 0);
INSERT INTO `sys_role_menu` VALUES (135, 3, 28, '2023-05-26 11:05:59', '2023-05-26 11:05:59', 0);
INSERT INTO `sys_role_menu` VALUES (136, 3, 29, '2023-05-26 11:05:59', '2023-05-26 11:05:59', 0);
INSERT INTO `sys_role_menu` VALUES (137, 3, 34, '2023-05-26 11:05:59', '2023-05-26 11:05:59', 0);
INSERT INTO `sys_role_menu` VALUES (138, 3, 30, '2023-05-26 11:05:59', '2023-05-26 11:05:59', 0);
INSERT INTO `sys_role_menu` VALUES (139, 3, 31, '2023-05-26 11:05:59', '2023-05-26 11:05:59', 0);
INSERT INTO `sys_role_menu` VALUES (140, 3, 32, '2023-05-26 11:05:59', '2023-05-26 11:05:59', 0);
INSERT INTO `sys_role_menu` VALUES (141, 3, 33, '2023-05-26 11:05:59', '2023-05-26 11:05:59', 0);
INSERT INTO `sys_role_menu` VALUES (142, 2, 4, '2023-05-26 11:12:08', '2023-05-26 11:12:12', 1);
INSERT INTO `sys_role_menu` VALUES (143, 2, 10, '2023-05-26 11:12:08', '2023-05-26 11:12:12', 1);
INSERT INTO `sys_role_menu` VALUES (144, 2, 11, '2023-05-26 11:12:08', '2023-05-26 11:12:12', 1);
INSERT INTO `sys_role_menu` VALUES (145, 2, 12, '2023-05-26 11:12:08', '2023-05-26 11:12:12', 1);
INSERT INTO `sys_role_menu` VALUES (146, 2, 13, '2023-05-26 11:12:08', '2023-05-26 11:12:12', 1);
INSERT INTO `sys_role_menu` VALUES (147, 2, 19, '2023-05-26 11:12:08', '2023-05-26 11:12:12', 1);
INSERT INTO `sys_role_menu` VALUES (148, 2, 11, '2023-05-26 11:12:12', '2023-05-26 11:12:19', 1);
INSERT INTO `sys_role_menu` VALUES (149, 2, 12, '2023-05-26 11:12:12', '2023-05-26 11:12:19', 1);
INSERT INTO `sys_role_menu` VALUES (150, 2, 13, '2023-05-26 11:12:12', '2023-05-26 11:12:19', 1);
INSERT INTO `sys_role_menu` VALUES (151, 2, 19, '2023-05-26 11:12:12', '2023-05-26 11:12:19', 1);
INSERT INTO `sys_role_menu` VALUES (152, 2, 2, '2023-05-26 11:12:19', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (153, 2, 3, '2023-05-26 11:12:20', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (154, 2, 6, '2023-05-26 11:12:20', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (155, 2, 7, '2023-05-26 11:12:20', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (156, 2, 8, '2023-05-26 11:12:20', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (157, 2, 9, '2023-05-26 11:12:20', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (158, 2, 18, '2023-05-26 11:12:20', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (159, 2, 4, '2023-05-26 11:12:20', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (160, 2, 10, '2023-05-26 11:12:20', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (161, 2, 11, '2023-05-26 11:12:20', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (162, 2, 12, '2023-05-26 11:12:20', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (163, 2, 13, '2023-05-26 11:12:20', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (164, 2, 19, '2023-05-26 11:12:20', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (165, 2, 5, '2023-05-26 11:12:20', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (166, 2, 14, '2023-05-26 11:12:20', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (167, 2, 15, '2023-05-26 11:12:20', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (168, 2, 16, '2023-05-26 11:12:20', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (169, 2, 17, '2023-05-26 11:12:21', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (170, 2, 20, '2023-05-26 11:12:21', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (171, 2, 21, '2023-05-26 11:12:21', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (172, 2, 24, '2023-05-26 11:12:21', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (173, 2, 25, '2023-05-26 11:12:21', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (174, 2, 26, '2023-05-26 11:12:21', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (175, 2, 22, '2023-05-26 11:12:21', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (176, 2, 23, '2023-05-26 11:12:21', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (177, 2, 27, '2023-05-26 11:12:21', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (178, 2, 28, '2023-05-26 11:12:21', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (179, 2, 29, '2023-05-26 11:12:21', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (180, 2, 34, '2023-05-26 11:12:21', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (181, 2, 30, '2023-05-26 11:12:21', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (182, 2, 31, '2023-05-26 11:12:21', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (183, 2, 32, '2023-05-26 11:12:21', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (184, 2, 33, '2023-05-26 11:12:22', '2023-05-26 11:32:27', 1);
INSERT INTO `sys_role_menu` VALUES (185, 2, 7, '2023-05-26 11:32:27', '2023-05-26 11:32:34', 1);
INSERT INTO `sys_role_menu` VALUES (186, 2, 8, '2023-05-26 11:32:27', '2023-05-26 11:32:34', 1);
INSERT INTO `sys_role_menu` VALUES (187, 2, 9, '2023-05-26 11:32:28', '2023-05-26 11:32:34', 1);
INSERT INTO `sys_role_menu` VALUES (188, 2, 18, '2023-05-26 11:32:28', '2023-05-26 11:32:34', 1);
INSERT INTO `sys_role_menu` VALUES (189, 2, 4, '2023-05-26 11:32:28', '2023-05-26 11:32:34', 1);
INSERT INTO `sys_role_menu` VALUES (190, 2, 10, '2023-05-26 11:32:28', '2023-05-26 11:32:34', 1);
INSERT INTO `sys_role_menu` VALUES (191, 2, 11, '2023-05-26 11:32:28', '2023-05-26 11:32:34', 1);
INSERT INTO `sys_role_menu` VALUES (192, 2, 12, '2023-05-26 11:32:28', '2023-05-26 11:32:34', 1);
INSERT INTO `sys_role_menu` VALUES (193, 2, 13, '2023-05-26 11:32:28', '2023-05-26 11:32:34', 1);
INSERT INTO `sys_role_menu` VALUES (194, 2, 19, '2023-05-26 11:32:28', '2023-05-26 11:32:34', 1);
INSERT INTO `sys_role_menu` VALUES (195, 2, 5, '2023-05-26 11:32:28', '2023-05-26 11:32:34', 1);
INSERT INTO `sys_role_menu` VALUES (196, 2, 14, '2023-05-26 11:32:28', '2023-05-26 11:32:34', 1);
INSERT INTO `sys_role_menu` VALUES (197, 2, 15, '2023-05-26 11:32:28', '2023-05-26 11:32:34', 1);
INSERT INTO `sys_role_menu` VALUES (198, 2, 16, '2023-05-26 11:32:28', '2023-05-26 11:32:34', 1);
INSERT INTO `sys_role_menu` VALUES (199, 2, 17, '2023-05-26 11:32:28', '2023-05-26 11:32:34', 1);
INSERT INTO `sys_role_menu` VALUES (200, 2, 20, '2023-05-26 11:32:28', '2023-05-26 11:32:34', 1);
INSERT INTO `sys_role_menu` VALUES (201, 2, 21, '2023-05-26 11:32:28', '2023-05-26 11:32:34', 1);
INSERT INTO `sys_role_menu` VALUES (202, 2, 24, '2023-05-26 11:32:28', '2023-05-26 11:32:34', 1);
INSERT INTO `sys_role_menu` VALUES (203, 2, 25, '2023-05-26 11:32:28', '2023-05-26 11:32:34', 1);
INSERT INTO `sys_role_menu` VALUES (204, 2, 26, '2023-05-26 11:32:28', '2023-05-26 11:32:34', 1);
INSERT INTO `sys_role_menu` VALUES (205, 2, 22, '2023-05-26 11:32:29', '2023-05-26 11:32:34', 1);
INSERT INTO `sys_role_menu` VALUES (206, 2, 23, '2023-05-26 11:32:29', '2023-05-26 11:32:34', 1);
INSERT INTO `sys_role_menu` VALUES (207, 2, 27, '2023-05-26 11:32:29', '2023-05-26 11:32:34', 1);
INSERT INTO `sys_role_menu` VALUES (208, 2, 28, '2023-05-26 11:32:29', '2023-05-26 11:32:34', 1);
INSERT INTO `sys_role_menu` VALUES (209, 2, 29, '2023-05-26 11:32:29', '2023-05-26 11:32:34', 1);
INSERT INTO `sys_role_menu` VALUES (210, 2, 34, '2023-05-26 11:32:29', '2023-05-26 11:32:34', 1);
INSERT INTO `sys_role_menu` VALUES (211, 2, 30, '2023-05-26 11:32:29', '2023-05-26 11:32:34', 1);
INSERT INTO `sys_role_menu` VALUES (212, 2, 31, '2023-05-26 11:32:29', '2023-05-26 11:32:34', 1);
INSERT INTO `sys_role_menu` VALUES (213, 2, 32, '2023-05-26 11:32:29', '2023-05-26 11:32:34', 1);
INSERT INTO `sys_role_menu` VALUES (214, 2, 33, '2023-05-26 11:32:29', '2023-05-26 11:32:34', 1);
INSERT INTO `sys_role_menu` VALUES (215, 2, 2, '2023-05-26 11:32:34', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (216, 2, 3, '2023-05-26 11:32:34', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (217, 2, 6, '2023-05-26 11:32:35', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (218, 2, 7, '2023-05-26 11:32:35', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (219, 2, 8, '2023-05-26 11:32:35', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (220, 2, 9, '2023-05-26 11:32:35', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (221, 2, 18, '2023-05-26 11:32:35', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (222, 2, 4, '2023-05-26 11:32:35', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (223, 2, 10, '2023-05-26 11:32:35', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (224, 2, 11, '2023-05-26 11:32:35', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (225, 2, 12, '2023-05-26 11:32:35', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (226, 2, 13, '2023-05-26 11:32:35', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (227, 2, 19, '2023-05-26 11:32:35', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (228, 2, 5, '2023-05-26 11:32:35', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (229, 2, 14, '2023-05-26 11:32:35', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (230, 2, 15, '2023-05-26 11:32:35', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (231, 2, 16, '2023-05-26 11:32:35', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (232, 2, 17, '2023-05-26 11:32:35', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (233, 2, 20, '2023-05-26 11:32:35', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (234, 2, 21, '2023-05-26 11:32:35', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (235, 2, 24, '2023-05-26 11:32:36', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (236, 2, 25, '2023-05-26 11:32:36', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (237, 2, 26, '2023-05-26 11:32:36', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (238, 2, 22, '2023-05-26 11:32:36', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (239, 2, 23, '2023-05-26 11:32:36', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (240, 2, 27, '2023-05-26 11:32:36', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (241, 2, 28, '2023-05-26 11:32:36', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (242, 2, 29, '2023-05-26 11:32:36', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (243, 2, 34, '2023-05-26 11:32:36', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (244, 2, 30, '2023-05-26 11:32:36', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (245, 2, 31, '2023-05-26 11:32:36', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (246, 2, 32, '2023-05-26 11:32:36', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (247, 2, 33, '2023-05-26 11:32:36', '2023-05-31 18:07:32', 1);
INSERT INTO `sys_role_menu` VALUES (248, 1, 2, '2023-05-27 11:19:32', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (249, 1, 3, '2023-05-27 11:19:32', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (250, 1, 6, '2023-05-27 11:19:32', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (251, 1, 7, '2023-05-27 11:19:32', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (252, 1, 8, '2023-05-27 11:19:32', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (253, 1, 9, '2023-05-27 11:19:32', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (254, 1, 18, '2023-05-27 11:19:32', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (255, 1, 4, '2023-05-27 11:19:32', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (256, 1, 10, '2023-05-27 11:19:33', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (257, 1, 11, '2023-05-27 11:19:33', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (258, 1, 12, '2023-05-27 11:19:33', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (259, 1, 13, '2023-05-27 11:19:33', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (260, 1, 19, '2023-05-27 11:19:33', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (261, 1, 39, '2023-05-27 11:19:33', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (262, 1, 5, '2023-05-27 11:19:33', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (263, 1, 14, '2023-05-27 11:19:33', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (264, 1, 15, '2023-05-27 11:19:33', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (265, 1, 16, '2023-05-27 11:19:33', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (266, 1, 17, '2023-05-27 11:19:33', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (267, 1, 20, '2023-05-27 11:19:33', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (268, 1, 21, '2023-05-27 11:19:33', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (269, 1, 24, '2023-05-27 11:19:33', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (270, 1, 25, '2023-05-27 11:19:33', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (271, 1, 26, '2023-05-27 11:19:34', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (272, 1, 22, '2023-05-27 11:19:34', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (273, 1, 23, '2023-05-27 11:19:34', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (274, 1, 27, '2023-05-27 11:19:34', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (275, 1, 28, '2023-05-27 11:19:34', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (276, 1, 29, '2023-05-27 11:19:34', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (277, 1, 34, '2023-05-27 11:19:34', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (278, 1, 30, '2023-05-27 11:19:34', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (279, 1, 31, '2023-05-27 11:19:34', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (280, 1, 32, '2023-05-27 11:19:34', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (281, 1, 33, '2023-05-27 11:19:34', '2023-05-31 17:16:37', 1);
INSERT INTO `sys_role_menu` VALUES (282, 1, 2, '2023-05-31 17:16:37', '2023-05-31 17:16:37', 0);
INSERT INTO `sys_role_menu` VALUES (283, 1, 3, '2023-05-31 17:16:37', '2023-05-31 17:16:37', 0);
INSERT INTO `sys_role_menu` VALUES (284, 1, 6, '2023-05-31 17:16:37', '2023-05-31 17:16:37', 0);
INSERT INTO `sys_role_menu` VALUES (285, 1, 7, '2023-05-31 17:16:37', '2023-05-31 17:16:37', 0);
INSERT INTO `sys_role_menu` VALUES (286, 1, 8, '2023-05-31 17:16:37', '2023-05-31 17:16:37', 0);
INSERT INTO `sys_role_menu` VALUES (287, 1, 9, '2023-05-31 17:16:37', '2023-05-31 17:16:37', 0);
INSERT INTO `sys_role_menu` VALUES (288, 1, 41, '2023-05-31 17:16:37', '2023-05-31 17:16:37', 0);
INSERT INTO `sys_role_menu` VALUES (289, 1, 4, '2023-05-31 17:16:37', '2023-05-31 17:16:37', 0);
INSERT INTO `sys_role_menu` VALUES (290, 1, 10, '2023-05-31 17:16:37', '2023-05-31 17:16:37', 0);
INSERT INTO `sys_role_menu` VALUES (291, 1, 11, '2023-05-31 17:16:37', '2023-05-31 17:16:37', 0);
INSERT INTO `sys_role_menu` VALUES (292, 1, 12, '2023-05-31 17:16:38', '2023-05-31 17:16:38', 0);
INSERT INTO `sys_role_menu` VALUES (293, 1, 13, '2023-05-31 17:16:38', '2023-05-31 17:16:38', 0);
INSERT INTO `sys_role_menu` VALUES (294, 1, 42, '2023-05-31 17:16:38', '2023-05-31 17:16:38', 0);
INSERT INTO `sys_role_menu` VALUES (295, 1, 5, '2023-05-31 17:16:38', '2023-05-31 17:16:38', 0);
INSERT INTO `sys_role_menu` VALUES (296, 1, 14, '2023-05-31 17:16:38', '2023-05-31 17:16:38', 0);
INSERT INTO `sys_role_menu` VALUES (297, 1, 15, '2023-05-31 17:16:38', '2023-05-31 17:16:38', 0);
INSERT INTO `sys_role_menu` VALUES (298, 1, 16, '2023-05-31 17:16:38', '2023-05-31 17:16:38', 0);
INSERT INTO `sys_role_menu` VALUES (299, 1, 17, '2023-05-31 17:16:38', '2023-05-31 17:16:38', 0);
INSERT INTO `sys_role_menu` VALUES (300, 1, 20, '2023-05-31 17:16:38', '2023-05-31 17:16:38', 0);
INSERT INTO `sys_role_menu` VALUES (301, 1, 21, '2023-05-31 17:16:38', '2023-05-31 17:16:38', 0);
INSERT INTO `sys_role_menu` VALUES (302, 1, 24, '2023-05-31 17:16:38', '2023-05-31 17:16:38', 0);
INSERT INTO `sys_role_menu` VALUES (303, 1, 25, '2023-05-31 17:16:38', '2023-05-31 17:16:38', 0);
INSERT INTO `sys_role_menu` VALUES (304, 1, 26, '2023-05-31 17:16:38', '2023-05-31 17:16:38', 0);
INSERT INTO `sys_role_menu` VALUES (305, 1, 22, '2023-05-31 17:16:38', '2023-05-31 17:16:38', 0);
INSERT INTO `sys_role_menu` VALUES (306, 1, 23, '2023-05-31 17:16:39', '2023-05-31 17:16:39', 0);
INSERT INTO `sys_role_menu` VALUES (307, 1, 27, '2023-05-31 17:16:39', '2023-05-31 17:16:39', 0);
INSERT INTO `sys_role_menu` VALUES (308, 1, 28, '2023-05-31 17:16:39', '2023-05-31 17:16:39', 0);
INSERT INTO `sys_role_menu` VALUES (309, 1, 29, '2023-05-31 17:16:39', '2023-05-31 17:16:39', 0);
INSERT INTO `sys_role_menu` VALUES (310, 1, 34, '2023-05-31 17:16:39', '2023-05-31 17:16:39', 0);
INSERT INTO `sys_role_menu` VALUES (311, 1, 30, '2023-05-31 17:16:39', '2023-05-31 17:16:39', 0);
INSERT INTO `sys_role_menu` VALUES (312, 1, 31, '2023-05-31 17:16:39', '2023-05-31 17:16:39', 0);
INSERT INTO `sys_role_menu` VALUES (313, 1, 32, '2023-05-31 17:16:39', '2023-05-31 17:16:39', 0);
INSERT INTO `sys_role_menu` VALUES (314, 1, 33, '2023-05-31 17:16:39', '2023-05-31 17:16:39', 0);
INSERT INTO `sys_role_menu` VALUES (315, 1, 45, '2023-05-31 17:16:39', '2023-05-31 17:16:39', 0);
INSERT INTO `sys_role_menu` VALUES (316, 1, 46, '2023-05-31 17:16:39', '2023-05-31 17:16:39', 0);
INSERT INTO `sys_role_menu` VALUES (317, 1, 47, '2023-05-31 17:16:39', '2023-05-31 17:16:39', 0);
INSERT INTO `sys_role_menu` VALUES (318, 1, 49, '2023-05-31 17:16:39', '2023-05-31 17:16:39', 0);
INSERT INTO `sys_role_menu` VALUES (319, 1, 55, '2023-05-31 17:16:39', '2023-05-31 17:16:39', 0);
INSERT INTO `sys_role_menu` VALUES (320, 1, 56, '2023-05-31 17:16:39', '2023-05-31 17:16:39', 0);
INSERT INTO `sys_role_menu` VALUES (321, 1, 57, '2023-05-31 17:16:40', '2023-05-31 17:16:40', 0);
INSERT INTO `sys_role_menu` VALUES (322, 1, 58, '2023-05-31 17:16:40', '2023-05-31 17:16:40', 0);
INSERT INTO `sys_role_menu` VALUES (323, 1, 59, '2023-05-31 17:16:40', '2023-05-31 17:16:40', 0);
INSERT INTO `sys_role_menu` VALUES (324, 1, 50, '2023-05-31 17:16:40', '2023-05-31 17:16:40', 0);
INSERT INTO `sys_role_menu` VALUES (325, 1, 51, '2023-05-31 17:16:40', '2023-05-31 17:16:40', 0);
INSERT INTO `sys_role_menu` VALUES (326, 1, 52, '2023-05-31 17:16:40', '2023-05-31 17:16:40', 0);
INSERT INTO `sys_role_menu` VALUES (327, 1, 53, '2023-05-31 17:16:40', '2023-05-31 17:16:40', 0);
INSERT INTO `sys_role_menu` VALUES (328, 1, 54, '2023-05-31 17:16:40', '2023-05-31 17:16:40', 0);
INSERT INTO `sys_role_menu` VALUES (329, 2, 6, '2023-05-31 18:07:32', '2023-05-31 18:08:09', 1);
INSERT INTO `sys_role_menu` VALUES (330, 2, 7, '2023-05-31 18:07:32', '2023-05-31 18:08:09', 1);
INSERT INTO `sys_role_menu` VALUES (331, 2, 9, '2023-05-31 18:07:32', '2023-05-31 18:08:09', 1);
INSERT INTO `sys_role_menu` VALUES (332, 2, 41, '2023-05-31 18:07:32', '2023-05-31 18:08:09', 1);
INSERT INTO `sys_role_menu` VALUES (333, 2, 10, '2023-05-31 18:07:32', '2023-05-31 18:08:09', 1);
INSERT INTO `sys_role_menu` VALUES (334, 2, 11, '2023-05-31 18:07:32', '2023-05-31 18:08:09', 1);
INSERT INTO `sys_role_menu` VALUES (335, 2, 13, '2023-05-31 18:07:32', '2023-05-31 18:08:09', 1);
INSERT INTO `sys_role_menu` VALUES (336, 2, 42, '2023-05-31 18:07:32', '2023-05-31 18:08:09', 1);
INSERT INTO `sys_role_menu` VALUES (337, 2, 5, '2023-05-31 18:07:32', '2023-05-31 18:08:09', 1);
INSERT INTO `sys_role_menu` VALUES (338, 2, 14, '2023-05-31 18:07:32', '2023-05-31 18:08:09', 1);
INSERT INTO `sys_role_menu` VALUES (339, 2, 15, '2023-05-31 18:07:33', '2023-05-31 18:08:09', 1);
INSERT INTO `sys_role_menu` VALUES (340, 2, 16, '2023-05-31 18:07:33', '2023-05-31 18:08:09', 1);
INSERT INTO `sys_role_menu` VALUES (341, 2, 17, '2023-05-31 18:07:33', '2023-05-31 18:08:09', 1);
INSERT INTO `sys_role_menu` VALUES (342, 2, 20, '2023-05-31 18:07:33', '2023-05-31 18:08:09', 1);
INSERT INTO `sys_role_menu` VALUES (343, 2, 21, '2023-05-31 18:07:33', '2023-05-31 18:08:09', 1);
INSERT INTO `sys_role_menu` VALUES (344, 2, 24, '2023-05-31 18:07:33', '2023-05-31 18:08:09', 1);
INSERT INTO `sys_role_menu` VALUES (345, 2, 25, '2023-05-31 18:07:33', '2023-05-31 18:08:09', 1);
INSERT INTO `sys_role_menu` VALUES (346, 2, 26, '2023-05-31 18:07:33', '2023-05-31 18:08:09', 1);
INSERT INTO `sys_role_menu` VALUES (347, 2, 22, '2023-05-31 18:07:33', '2023-05-31 18:08:09', 1);
INSERT INTO `sys_role_menu` VALUES (348, 2, 23, '2023-05-31 18:07:33', '2023-05-31 18:08:09', 1);
INSERT INTO `sys_role_menu` VALUES (349, 2, 27, '2023-05-31 18:07:33', '2023-05-31 18:08:09', 1);
INSERT INTO `sys_role_menu` VALUES (350, 2, 28, '2023-05-31 18:07:33', '2023-05-31 18:08:09', 1);
INSERT INTO `sys_role_menu` VALUES (351, 2, 29, '2023-05-31 18:07:33', '2023-05-31 18:08:09', 1);
INSERT INTO `sys_role_menu` VALUES (352, 2, 34, '2023-05-31 18:07:33', '2023-05-31 18:08:09', 1);
INSERT INTO `sys_role_menu` VALUES (353, 2, 30, '2023-05-31 18:07:34', '2023-05-31 18:08:09', 1);
INSERT INTO `sys_role_menu` VALUES (354, 2, 31, '2023-05-31 18:07:34', '2023-05-31 18:08:09', 1);
INSERT INTO `sys_role_menu` VALUES (355, 2, 32, '2023-05-31 18:07:34', '2023-05-31 18:08:09', 1);
INSERT INTO `sys_role_menu` VALUES (356, 2, 33, '2023-05-31 18:07:34', '2023-05-31 18:08:09', 1);
INSERT INTO `sys_role_menu` VALUES (357, 2, 6, '2023-05-31 18:08:09', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (358, 2, 7, '2023-05-31 18:08:09', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (359, 2, 9, '2023-05-31 18:08:09', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (360, 2, 41, '2023-05-31 18:08:09', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (361, 2, 10, '2023-05-31 18:08:09', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (362, 2, 11, '2023-05-31 18:08:09', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (363, 2, 13, '2023-05-31 18:08:09', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (364, 2, 42, '2023-05-31 18:08:10', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (365, 2, 5, '2023-05-31 18:08:10', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (366, 2, 14, '2023-05-31 18:08:10', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (367, 2, 15, '2023-05-31 18:08:10', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (368, 2, 16, '2023-05-31 18:08:10', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (369, 2, 17, '2023-05-31 18:08:10', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (370, 2, 20, '2023-05-31 18:08:10', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (371, 2, 21, '2023-05-31 18:08:10', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (372, 2, 24, '2023-05-31 18:08:10', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (373, 2, 25, '2023-05-31 18:08:10', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (374, 2, 26, '2023-05-31 18:08:10', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (375, 2, 22, '2023-05-31 18:08:10', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (376, 2, 23, '2023-05-31 18:08:10', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (377, 2, 27, '2023-05-31 18:08:10', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (378, 2, 28, '2023-05-31 18:08:10', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (379, 2, 29, '2023-05-31 18:08:11', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (380, 2, 34, '2023-05-31 18:08:11', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (381, 2, 30, '2023-05-31 18:08:11', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (382, 2, 31, '2023-05-31 18:08:11', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (383, 2, 32, '2023-05-31 18:08:11', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (384, 2, 33, '2023-05-31 18:08:11', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (385, 2, 45, '2023-05-31 18:08:11', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (386, 2, 46, '2023-05-31 18:08:11', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (387, 2, 47, '2023-05-31 18:08:11', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (388, 2, 49, '2023-05-31 18:08:11', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (389, 2, 55, '2023-05-31 18:08:11', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (390, 2, 56, '2023-05-31 18:08:11', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (391, 2, 57, '2023-05-31 18:08:11', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (392, 2, 58, '2023-05-31 18:08:11', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (393, 2, 59, '2023-05-31 18:08:11', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (394, 2, 50, '2023-05-31 18:08:11', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (395, 2, 51, '2023-05-31 18:08:12', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (396, 2, 52, '2023-05-31 18:08:12', '2023-05-31 18:13:21', 1);
INSERT INTO `sys_role_menu` VALUES (397, 12, 6, '2023-05-31 18:09:39', '2023-05-31 19:20:05', 1);
INSERT INTO `sys_role_menu` VALUES (398, 12, 7, '2023-05-31 18:09:40', '2023-05-31 19:20:05', 1);
INSERT INTO `sys_role_menu` VALUES (399, 12, 9, '2023-05-31 18:09:40', '2023-05-31 19:20:05', 1);
INSERT INTO `sys_role_menu` VALUES (400, 12, 41, '2023-05-31 18:09:40', '2023-05-31 19:20:05', 1);
INSERT INTO `sys_role_menu` VALUES (401, 12, 10, '2023-05-31 18:09:40', '2023-05-31 19:20:05', 1);
INSERT INTO `sys_role_menu` VALUES (402, 12, 11, '2023-05-31 18:09:40', '2023-05-31 19:20:05', 1);
INSERT INTO `sys_role_menu` VALUES (403, 12, 13, '2023-05-31 18:09:40', '2023-05-31 19:20:05', 1);
INSERT INTO `sys_role_menu` VALUES (404, 12, 42, '2023-05-31 18:09:40', '2023-05-31 19:20:05', 1);
INSERT INTO `sys_role_menu` VALUES (405, 12, 5, '2023-05-31 18:09:40', '2023-05-31 19:20:05', 1);
INSERT INTO `sys_role_menu` VALUES (406, 12, 14, '2023-05-31 18:09:40', '2023-05-31 19:20:05', 1);
INSERT INTO `sys_role_menu` VALUES (407, 12, 15, '2023-05-31 18:09:40', '2023-05-31 19:20:05', 1);
INSERT INTO `sys_role_menu` VALUES (408, 12, 16, '2023-05-31 18:09:40', '2023-05-31 19:20:05', 1);
INSERT INTO `sys_role_menu` VALUES (409, 12, 17, '2023-05-31 18:09:40', '2023-05-31 19:20:05', 1);
INSERT INTO `sys_role_menu` VALUES (410, 12, 20, '2023-05-31 18:09:40', '2023-05-31 19:20:05', 1);
INSERT INTO `sys_role_menu` VALUES (411, 12, 21, '2023-05-31 18:09:40', '2023-05-31 19:20:05', 1);
INSERT INTO `sys_role_menu` VALUES (412, 12, 24, '2023-05-31 18:09:40', '2023-05-31 19:20:05', 1);
INSERT INTO `sys_role_menu` VALUES (413, 12, 25, '2023-05-31 18:09:40', '2023-05-31 19:20:05', 1);
INSERT INTO `sys_role_menu` VALUES (414, 12, 26, '2023-05-31 18:09:41', '2023-05-31 19:20:05', 1);
INSERT INTO `sys_role_menu` VALUES (415, 12, 22, '2023-05-31 18:09:41', '2023-05-31 19:20:05', 1);
INSERT INTO `sys_role_menu` VALUES (416, 12, 23, '2023-05-31 18:09:41', '2023-05-31 19:20:05', 1);
INSERT INTO `sys_role_menu` VALUES (417, 12, 27, '2023-05-31 18:09:41', '2023-05-31 19:20:05', 1);
INSERT INTO `sys_role_menu` VALUES (418, 12, 28, '2023-05-31 18:09:41', '2023-05-31 19:20:05', 1);
INSERT INTO `sys_role_menu` VALUES (419, 12, 29, '2023-05-31 18:09:41', '2023-05-31 19:20:05', 1);
INSERT INTO `sys_role_menu` VALUES (420, 12, 34, '2023-05-31 18:09:41', '2023-05-31 19:20:05', 1);
INSERT INTO `sys_role_menu` VALUES (421, 12, 30, '2023-05-31 18:09:41', '2023-05-31 19:20:05', 1);
INSERT INTO `sys_role_menu` VALUES (422, 12, 31, '2023-05-31 18:09:41', '2023-05-31 19:20:05', 1);
INSERT INTO `sys_role_menu` VALUES (423, 12, 32, '2023-05-31 18:09:41', '2023-05-31 19:20:05', 1);
INSERT INTO `sys_role_menu` VALUES (424, 12, 33, '2023-05-31 18:09:41', '2023-05-31 19:20:05', 1);
INSERT INTO `sys_role_menu` VALUES (425, 2, 6, '2023-05-31 18:13:21', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (426, 2, 7, '2023-05-31 18:13:21', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (427, 2, 9, '2023-05-31 18:13:21', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (428, 2, 41, '2023-05-31 18:13:21', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (429, 2, 10, '2023-05-31 18:13:21', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (430, 2, 11, '2023-05-31 18:13:21', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (431, 2, 13, '2023-05-31 18:13:21', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (432, 2, 42, '2023-05-31 18:13:21', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (433, 2, 5, '2023-05-31 18:13:21', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (434, 2, 14, '2023-05-31 18:13:21', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (435, 2, 15, '2023-05-31 18:13:21', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (436, 2, 16, '2023-05-31 18:13:21', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (437, 2, 17, '2023-05-31 18:13:21', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (438, 2, 20, '2023-05-31 18:13:21', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (439, 2, 21, '2023-05-31 18:13:22', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (440, 2, 24, '2023-05-31 18:13:22', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (441, 2, 25, '2023-05-31 18:13:22', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (442, 2, 26, '2023-05-31 18:13:22', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (443, 2, 22, '2023-05-31 18:13:22', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (444, 2, 23, '2023-05-31 18:13:22', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (445, 2, 27, '2023-05-31 18:13:22', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (446, 2, 28, '2023-05-31 18:13:22', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (447, 2, 29, '2023-05-31 18:13:22', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (448, 2, 34, '2023-05-31 18:13:22', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (449, 2, 30, '2023-05-31 18:13:22', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (450, 2, 31, '2023-05-31 18:13:22', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (451, 2, 32, '2023-05-31 18:13:22', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (452, 2, 33, '2023-05-31 18:13:22', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (453, 2, 45, '2023-05-31 18:13:22', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (454, 2, 46, '2023-05-31 18:13:23', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (455, 2, 47, '2023-05-31 18:13:23', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (456, 2, 49, '2023-05-31 18:13:23', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (457, 2, 55, '2023-05-31 18:13:23', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (458, 2, 56, '2023-05-31 18:13:23', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (459, 2, 57, '2023-05-31 18:13:23', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (460, 2, 58, '2023-05-31 18:13:23', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (461, 2, 59, '2023-05-31 18:13:23', '2023-05-31 18:15:52', 1);
INSERT INTO `sys_role_menu` VALUES (462, 2, 6, '2023-05-31 18:15:52', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (463, 2, 7, '2023-05-31 18:15:52', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (464, 2, 9, '2023-05-31 18:15:52', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (465, 2, 41, '2023-05-31 18:15:53', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (466, 2, 10, '2023-05-31 18:15:53', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (467, 2, 11, '2023-05-31 18:15:53', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (468, 2, 13, '2023-05-31 18:15:53', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (469, 2, 42, '2023-05-31 18:15:53', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (470, 2, 5, '2023-05-31 18:15:53', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (471, 2, 14, '2023-05-31 18:15:53', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (472, 2, 15, '2023-05-31 18:15:53', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (473, 2, 16, '2023-05-31 18:15:53', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (474, 2, 17, '2023-05-31 18:15:53', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (475, 2, 20, '2023-05-31 18:15:53', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (476, 2, 21, '2023-05-31 18:15:53', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (477, 2, 24, '2023-05-31 18:15:53', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (478, 2, 25, '2023-05-31 18:15:53', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (479, 2, 26, '2023-05-31 18:15:53', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (480, 2, 22, '2023-05-31 18:15:53', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (481, 2, 23, '2023-05-31 18:15:54', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (482, 2, 27, '2023-05-31 18:15:54', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (483, 2, 28, '2023-05-31 18:15:54', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (484, 2, 29, '2023-05-31 18:15:54', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (485, 2, 34, '2023-05-31 18:15:54', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (486, 2, 30, '2023-05-31 18:15:54', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (487, 2, 31, '2023-05-31 18:15:54', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (488, 2, 32, '2023-05-31 18:15:54', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (489, 2, 33, '2023-05-31 18:15:54', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (490, 2, 45, '2023-05-31 18:15:54', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (491, 2, 46, '2023-05-31 18:15:54', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (492, 2, 47, '2023-05-31 18:15:54', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (493, 2, 49, '2023-05-31 18:15:54', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (494, 2, 55, '2023-05-31 18:15:54', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (495, 2, 56, '2023-05-31 18:15:54', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (496, 2, 57, '2023-05-31 18:15:55', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (497, 2, 58, '2023-05-31 18:15:55', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (498, 2, 59, '2023-05-31 18:15:55', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (499, 2, 60, '2023-05-31 18:15:55', '2023-07-17 14:13:04', 1);
INSERT INTO `sys_role_menu` VALUES (500, 12, 6, '2023-05-31 19:20:05', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (501, 12, 7, '2023-05-31 19:20:05', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (502, 12, 9, '2023-05-31 19:20:05', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (503, 12, 41, '2023-05-31 19:20:05', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (504, 12, 10, '2023-05-31 19:20:05', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (505, 12, 11, '2023-05-31 19:20:05', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (506, 12, 13, '2023-05-31 19:20:05', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (507, 12, 42, '2023-05-31 19:20:05', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (508, 12, 5, '2023-05-31 19:20:05', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (509, 12, 14, '2023-05-31 19:20:05', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (510, 12, 15, '2023-05-31 19:20:05', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (511, 12, 16, '2023-05-31 19:20:06', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (512, 12, 17, '2023-05-31 19:20:06', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (513, 12, 20, '2023-05-31 19:20:06', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (514, 12, 21, '2023-05-31 19:20:06', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (515, 12, 24, '2023-05-31 19:20:06', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (516, 12, 25, '2023-05-31 19:20:06', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (517, 12, 26, '2023-05-31 19:20:06', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (518, 12, 22, '2023-05-31 19:20:06', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (519, 12, 23, '2023-05-31 19:20:06', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (520, 12, 27, '2023-05-31 19:20:06', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (521, 12, 28, '2023-05-31 19:20:06', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (522, 12, 29, '2023-05-31 19:20:06', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (523, 12, 34, '2023-05-31 19:20:06', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (524, 12, 30, '2023-05-31 19:20:06', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (525, 12, 31, '2023-05-31 19:20:06', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (526, 12, 32, '2023-05-31 19:20:07', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (527, 12, 33, '2023-05-31 19:20:07', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (528, 12, 46, '2023-05-31 19:20:07', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (529, 12, 47, '2023-05-31 19:20:07', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (530, 12, 49, '2023-05-31 19:20:07', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (531, 12, 62, '2023-05-31 19:20:07', '2023-05-31 19:32:58', 1);
INSERT INTO `sys_role_menu` VALUES (532, 12, 47, '2023-05-31 19:32:58', '2023-05-31 19:58:09', 1);
INSERT INTO `sys_role_menu` VALUES (533, 12, 45, '2023-05-31 19:32:58', '2023-05-31 19:58:09', 1);
INSERT INTO `sys_role_menu` VALUES (534, 12, 46, '2023-05-31 19:32:58', '2023-05-31 19:58:09', 1);
INSERT INTO `sys_role_menu` VALUES (535, 12, 45, '2023-05-31 19:58:09', '2023-07-17 14:13:12', 1);
INSERT INTO `sys_role_menu` VALUES (536, 12, 46, '2023-05-31 19:58:09', '2023-07-17 14:13:12', 1);
INSERT INTO `sys_role_menu` VALUES (537, 12, 47, '2023-05-31 19:58:09', '2023-07-17 14:13:12', 1);
INSERT INTO `sys_role_menu` VALUES (538, 2, 2, '2023-07-17 14:13:04', '2023-07-17 14:13:04', 0);
INSERT INTO `sys_role_menu` VALUES (539, 2, 3, '2023-07-17 14:13:04', '2023-07-17 14:13:04', 0);
INSERT INTO `sys_role_menu` VALUES (540, 2, 6, '2023-07-17 14:13:04', '2023-07-17 14:13:04', 0);
INSERT INTO `sys_role_menu` VALUES (541, 2, 7, '2023-07-17 14:13:04', '2023-07-17 14:13:04', 0);
INSERT INTO `sys_role_menu` VALUES (542, 2, 8, '2023-07-17 14:13:04', '2023-07-17 14:13:04', 0);
INSERT INTO `sys_role_menu` VALUES (543, 2, 9, '2023-07-17 14:13:04', '2023-07-17 14:13:04', 0);
INSERT INTO `sys_role_menu` VALUES (544, 2, 41, '2023-07-17 14:13:04', '2023-07-17 14:13:04', 0);
INSERT INTO `sys_role_menu` VALUES (545, 2, 4, '2023-07-17 14:13:04', '2023-07-17 14:13:04', 0);
INSERT INTO `sys_role_menu` VALUES (546, 2, 10, '2023-07-17 14:13:04', '2023-07-17 14:13:04', 0);
INSERT INTO `sys_role_menu` VALUES (547, 2, 11, '2023-07-17 14:13:04', '2023-07-17 14:13:04', 0);
INSERT INTO `sys_role_menu` VALUES (548, 2, 12, '2023-07-17 14:13:04', '2023-07-17 14:13:04', 0);
INSERT INTO `sys_role_menu` VALUES (549, 2, 13, '2023-07-17 14:13:04', '2023-07-17 14:13:04', 0);
INSERT INTO `sys_role_menu` VALUES (550, 2, 42, '2023-07-17 14:13:04', '2023-07-17 14:13:04', 0);
INSERT INTO `sys_role_menu` VALUES (551, 2, 5, '2023-07-17 14:13:04', '2023-07-17 14:13:04', 0);
INSERT INTO `sys_role_menu` VALUES (552, 2, 14, '2023-07-17 14:13:04', '2023-07-17 14:13:04', 0);
INSERT INTO `sys_role_menu` VALUES (553, 2, 15, '2023-07-17 14:13:05', '2023-07-17 14:13:05', 0);
INSERT INTO `sys_role_menu` VALUES (554, 2, 16, '2023-07-17 14:13:05', '2023-07-17 14:13:05', 0);
INSERT INTO `sys_role_menu` VALUES (555, 2, 17, '2023-07-17 14:13:05', '2023-07-17 14:13:05', 0);
INSERT INTO `sys_role_menu` VALUES (556, 2, 20, '2023-07-17 14:13:05', '2023-07-17 14:13:05', 0);
INSERT INTO `sys_role_menu` VALUES (557, 2, 21, '2023-07-17 14:13:05', '2023-07-17 14:13:05', 0);
INSERT INTO `sys_role_menu` VALUES (558, 2, 24, '2023-07-17 14:13:05', '2023-07-17 14:13:05', 0);
INSERT INTO `sys_role_menu` VALUES (559, 2, 25, '2023-07-17 14:13:05', '2023-07-17 14:13:05', 0);
INSERT INTO `sys_role_menu` VALUES (560, 2, 26, '2023-07-17 14:13:05', '2023-07-17 14:13:05', 0);
INSERT INTO `sys_role_menu` VALUES (561, 2, 22, '2023-07-17 14:13:05', '2023-07-17 14:13:05', 0);
INSERT INTO `sys_role_menu` VALUES (562, 2, 23, '2023-07-17 14:13:05', '2023-07-17 14:13:05', 0);
INSERT INTO `sys_role_menu` VALUES (563, 2, 27, '2023-07-17 14:13:05', '2023-07-17 14:13:05', 0);
INSERT INTO `sys_role_menu` VALUES (564, 2, 28, '2023-07-17 14:13:05', '2023-07-17 14:13:05', 0);
INSERT INTO `sys_role_menu` VALUES (565, 2, 29, '2023-07-17 14:13:05', '2023-07-17 14:13:05', 0);
INSERT INTO `sys_role_menu` VALUES (566, 2, 34, '2023-07-17 14:13:05', '2023-07-17 14:13:05', 0);
INSERT INTO `sys_role_menu` VALUES (567, 2, 30, '2023-07-17 14:13:05', '2023-07-17 14:13:05', 0);
INSERT INTO `sys_role_menu` VALUES (568, 2, 31, '2023-07-17 14:13:05', '2023-07-17 14:13:05', 0);
INSERT INTO `sys_role_menu` VALUES (569, 2, 32, '2023-07-17 14:13:05', '2023-07-17 14:13:05', 0);
INSERT INTO `sys_role_menu` VALUES (570, 2, 33, '2023-07-17 14:13:05', '2023-07-17 14:13:05', 0);
INSERT INTO `sys_role_menu` VALUES (571, 2, 45, '2023-07-17 14:13:06', '2023-07-17 14:13:06', 0);
INSERT INTO `sys_role_menu` VALUES (572, 2, 46, '2023-07-17 14:13:06', '2023-07-17 14:13:06', 0);
INSERT INTO `sys_role_menu` VALUES (573, 2, 47, '2023-07-17 14:13:06', '2023-07-17 14:13:06', 0);
INSERT INTO `sys_role_menu` VALUES (574, 2, 49, '2023-07-17 14:13:06', '2023-07-17 14:13:06', 0);
INSERT INTO `sys_role_menu` VALUES (575, 2, 55, '2023-07-17 14:13:06', '2023-07-17 14:13:06', 0);
INSERT INTO `sys_role_menu` VALUES (576, 2, 56, '2023-07-17 14:13:06', '2023-07-17 14:13:06', 0);
INSERT INTO `sys_role_menu` VALUES (577, 2, 58, '2023-07-17 14:13:06', '2023-07-17 14:13:06', 0);
INSERT INTO `sys_role_menu` VALUES (578, 2, 59, '2023-07-17 14:13:06', '2023-07-17 14:13:06', 0);
INSERT INTO `sys_role_menu` VALUES (579, 12, 2, '2023-07-17 14:13:12', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (580, 12, 3, '2023-07-17 14:13:13', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (581, 12, 6, '2023-07-17 14:13:13', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (582, 12, 7, '2023-07-17 14:13:13', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (583, 12, 8, '2023-07-17 14:13:13', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (584, 12, 9, '2023-07-17 14:13:13', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (585, 12, 41, '2023-07-17 14:13:13', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (586, 12, 4, '2023-07-17 14:13:13', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (587, 12, 10, '2023-07-17 14:13:13', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (588, 12, 11, '2023-07-17 14:13:13', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (589, 12, 12, '2023-07-17 14:13:13', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (590, 12, 13, '2023-07-17 14:13:13', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (591, 12, 42, '2023-07-17 14:13:13', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (592, 12, 5, '2023-07-17 14:13:13', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (593, 12, 14, '2023-07-17 14:13:13', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (594, 12, 15, '2023-07-17 14:13:13', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (595, 12, 16, '2023-07-17 14:13:13', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (596, 12, 17, '2023-07-17 14:13:13', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (597, 12, 20, '2023-07-17 14:13:14', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (598, 12, 21, '2023-07-17 14:13:14', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (599, 12, 24, '2023-07-17 14:13:14', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (600, 12, 25, '2023-07-17 14:13:14', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (601, 12, 26, '2023-07-17 14:13:14', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (602, 12, 22, '2023-07-17 14:13:14', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (603, 12, 23, '2023-07-17 14:13:14', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (604, 12, 27, '2023-07-17 14:13:14', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (605, 12, 28, '2023-07-17 14:13:14', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (606, 12, 29, '2023-07-17 14:13:14', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (607, 12, 34, '2023-07-17 14:13:14', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (608, 12, 30, '2023-07-17 14:13:14', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (609, 12, 31, '2023-07-17 14:13:14', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (610, 12, 32, '2023-07-17 14:13:14', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (611, 12, 33, '2023-07-17 14:13:14', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (612, 12, 45, '2023-07-17 14:13:14', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (613, 12, 46, '2023-07-17 14:13:14', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (614, 12, 47, '2023-07-17 14:13:15', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (615, 12, 49, '2023-07-17 14:13:15', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (616, 12, 55, '2023-07-17 14:13:15', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (617, 12, 56, '2023-07-17 14:13:15', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (618, 12, 61, '2023-07-17 14:13:15', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (619, 12, 62, '2023-07-17 14:13:15', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (620, 12, 58, '2023-07-17 14:13:15', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (621, 12, 59, '2023-07-17 14:13:15', '2023-07-18 09:30:55', 1);
INSERT INTO `sys_role_menu` VALUES (622, 12, 45, '2023-07-18 09:30:56', '2023-07-18 09:34:17', 1);
INSERT INTO `sys_role_menu` VALUES (623, 12, 46, '2023-07-18 09:30:56', '2023-07-18 09:34:17', 1);
INSERT INTO `sys_role_menu` VALUES (624, 12, 47, '2023-07-18 09:30:56', '2023-07-18 09:34:17', 1);
INSERT INTO `sys_role_menu` VALUES (625, 12, 49, '2023-07-18 09:30:56', '2023-07-18 09:34:17', 1);
INSERT INTO `sys_role_menu` VALUES (626, 12, 55, '2023-07-18 09:30:56', '2023-07-18 09:34:17', 1);
INSERT INTO `sys_role_menu` VALUES (627, 12, 56, '2023-07-18 09:30:56', '2023-07-18 09:34:17', 1);
INSERT INTO `sys_role_menu` VALUES (628, 12, 61, '2023-07-18 09:30:56', '2023-07-18 09:34:17', 1);
INSERT INTO `sys_role_menu` VALUES (629, 12, 62, '2023-07-18 09:30:56', '2023-07-18 09:34:17', 1);
INSERT INTO `sys_role_menu` VALUES (630, 12, 58, '2023-07-18 09:30:56', '2023-07-18 09:34:17', 1);
INSERT INTO `sys_role_menu` VALUES (631, 12, 59, '2023-07-18 09:30:56', '2023-07-18 09:34:17', 1);
INSERT INTO `sys_role_menu` VALUES (632, 12, 6, '2023-07-18 09:34:17', '2023-07-18 09:35:16', 1);
INSERT INTO `sys_role_menu` VALUES (633, 12, 45, '2023-07-18 09:34:17', '2023-07-18 09:35:16', 1);
INSERT INTO `sys_role_menu` VALUES (634, 12, 46, '2023-07-18 09:34:17', '2023-07-18 09:35:16', 1);
INSERT INTO `sys_role_menu` VALUES (635, 12, 47, '2023-07-18 09:34:17', '2023-07-18 09:35:16', 1);
INSERT INTO `sys_role_menu` VALUES (636, 12, 49, '2023-07-18 09:34:17', '2023-07-18 09:35:16', 1);
INSERT INTO `sys_role_menu` VALUES (637, 12, 55, '2023-07-18 09:34:17', '2023-07-18 09:35:16', 1);
INSERT INTO `sys_role_menu` VALUES (638, 12, 56, '2023-07-18 09:34:17', '2023-07-18 09:35:16', 1);
INSERT INTO `sys_role_menu` VALUES (639, 12, 61, '2023-07-18 09:34:17', '2023-07-18 09:35:16', 1);
INSERT INTO `sys_role_menu` VALUES (640, 12, 62, '2023-07-18 09:34:17', '2023-07-18 09:35:16', 1);
INSERT INTO `sys_role_menu` VALUES (641, 12, 58, '2023-07-18 09:34:17', '2023-07-18 09:35:16', 1);
INSERT INTO `sys_role_menu` VALUES (642, 12, 59, '2023-07-18 09:34:17', '2023-07-18 09:35:16', 1);
INSERT INTO `sys_role_menu` VALUES (643, 12, 2, '2023-07-18 09:34:17', '2023-07-18 09:35:16', 1);
INSERT INTO `sys_role_menu` VALUES (644, 12, 3, '2023-07-18 09:34:17', '2023-07-18 09:35:16', 1);
INSERT INTO `sys_role_menu` VALUES (645, 12, 45, '2023-07-18 09:35:16', '2023-07-18 09:35:25', 1);
INSERT INTO `sys_role_menu` VALUES (646, 12, 46, '2023-07-18 09:35:16', '2023-07-18 09:35:25', 1);
INSERT INTO `sys_role_menu` VALUES (647, 12, 47, '2023-07-18 09:35:16', '2023-07-18 09:35:25', 1);
INSERT INTO `sys_role_menu` VALUES (648, 12, 49, '2023-07-18 09:35:16', '2023-07-18 09:35:25', 1);
INSERT INTO `sys_role_menu` VALUES (649, 12, 55, '2023-07-18 09:35:16', '2023-07-18 09:35:25', 1);
INSERT INTO `sys_role_menu` VALUES (650, 12, 56, '2023-07-18 09:35:16', '2023-07-18 09:35:25', 1);
INSERT INTO `sys_role_menu` VALUES (651, 12, 61, '2023-07-18 09:35:17', '2023-07-18 09:35:25', 1);
INSERT INTO `sys_role_menu` VALUES (652, 12, 62, '2023-07-18 09:35:17', '2023-07-18 09:35:25', 1);
INSERT INTO `sys_role_menu` VALUES (653, 12, 58, '2023-07-18 09:35:17', '2023-07-18 09:35:25', 1);
INSERT INTO `sys_role_menu` VALUES (654, 12, 59, '2023-07-18 09:35:17', '2023-07-18 09:35:25', 1);
INSERT INTO `sys_role_menu` VALUES (655, 12, 6, '2023-07-18 09:35:25', '2023-07-18 09:38:35', 1);
INSERT INTO `sys_role_menu` VALUES (656, 12, 45, '2023-07-18 09:35:25', '2023-07-18 09:38:35', 1);
INSERT INTO `sys_role_menu` VALUES (657, 12, 46, '2023-07-18 09:35:26', '2023-07-18 09:38:35', 1);
INSERT INTO `sys_role_menu` VALUES (658, 12, 47, '2023-07-18 09:35:26', '2023-07-18 09:38:35', 1);
INSERT INTO `sys_role_menu` VALUES (659, 12, 49, '2023-07-18 09:35:26', '2023-07-18 09:38:35', 1);
INSERT INTO `sys_role_menu` VALUES (660, 12, 55, '2023-07-18 09:35:26', '2023-07-18 09:38:35', 1);
INSERT INTO `sys_role_menu` VALUES (661, 12, 56, '2023-07-18 09:35:26', '2023-07-18 09:38:35', 1);
INSERT INTO `sys_role_menu` VALUES (662, 12, 61, '2023-07-18 09:35:26', '2023-07-18 09:38:35', 1);
INSERT INTO `sys_role_menu` VALUES (663, 12, 62, '2023-07-18 09:35:26', '2023-07-18 09:38:35', 1);
INSERT INTO `sys_role_menu` VALUES (664, 12, 58, '2023-07-18 09:35:26', '2023-07-18 09:38:35', 1);
INSERT INTO `sys_role_menu` VALUES (665, 12, 59, '2023-07-18 09:35:26', '2023-07-18 09:38:35', 1);
INSERT INTO `sys_role_menu` VALUES (666, 12, 2, '2023-07-18 09:35:26', '2023-07-18 09:38:35', 1);
INSERT INTO `sys_role_menu` VALUES (667, 12, 3, '2023-07-18 09:35:26', '2023-07-18 09:38:35', 1);
INSERT INTO `sys_role_menu` VALUES (668, 12, 7, '2023-07-18 09:38:35', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (669, 12, 8, '2023-07-18 09:38:35', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (670, 12, 9, '2023-07-18 09:38:35', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (671, 12, 41, '2023-07-18 09:38:35', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (672, 12, 11, '2023-07-18 09:38:35', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (673, 12, 12, '2023-07-18 09:38:35', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (674, 12, 13, '2023-07-18 09:38:36', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (675, 12, 42, '2023-07-18 09:38:36', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (676, 12, 5, '2023-07-18 09:38:36', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (677, 12, 14, '2023-07-18 09:38:36', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (678, 12, 15, '2023-07-18 09:38:36', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (679, 12, 16, '2023-07-18 09:38:36', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (680, 12, 17, '2023-07-18 09:38:36', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (681, 12, 20, '2023-07-18 09:38:36', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (682, 12, 21, '2023-07-18 09:38:36', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (683, 12, 24, '2023-07-18 09:38:36', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (684, 12, 25, '2023-07-18 09:38:36', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (685, 12, 26, '2023-07-18 09:38:36', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (686, 12, 22, '2023-07-18 09:38:36', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (687, 12, 23, '2023-07-18 09:38:36', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (688, 12, 27, '2023-07-18 09:38:36', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (689, 12, 28, '2023-07-18 09:38:36', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (690, 12, 29, '2023-07-18 09:38:36', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (691, 12, 34, '2023-07-18 09:38:37', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (692, 12, 30, '2023-07-18 09:38:37', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (693, 12, 31, '2023-07-18 09:38:37', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (694, 12, 32, '2023-07-18 09:38:37', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (695, 12, 33, '2023-07-18 09:38:37', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (696, 12, 2, '2023-07-18 09:38:37', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (697, 12, 3, '2023-07-18 09:38:37', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (698, 12, 4, '2023-07-18 09:38:37', '2023-07-18 09:45:00', 1);
INSERT INTO `sys_role_menu` VALUES (699, 12, 6, '2023-07-18 09:45:06', '2023-07-18 10:45:14', 1);
INSERT INTO `sys_role_menu` VALUES (700, 12, 2, '2023-07-18 09:45:06', '2023-07-18 10:45:14', 1);
INSERT INTO `sys_role_menu` VALUES (701, 12, 3, '2023-07-18 09:45:06', '2023-07-18 10:45:14', 1);
INSERT INTO `sys_role_menu` VALUES (702, 12, 6, '2023-07-18 10:45:14', '2023-07-18 10:45:19', 1);
INSERT INTO `sys_role_menu` VALUES (703, 12, 7, '2023-07-18 10:45:14', '2023-07-18 10:45:19', 1);
INSERT INTO `sys_role_menu` VALUES (704, 12, 2, '2023-07-18 10:45:14', '2023-07-18 10:45:19', 1);
INSERT INTO `sys_role_menu` VALUES (705, 12, 3, '2023-07-18 10:45:14', '2023-07-18 10:45:19', 1);
INSERT INTO `sys_role_menu` VALUES (706, 12, 6, '2023-07-18 10:45:23', '2023-07-18 10:45:23', 0);
INSERT INTO `sys_role_menu` VALUES (707, 12, 2, '2023-07-18 10:45:23', '2023-07-18 10:45:23', 0);
INSERT INTO `sys_role_menu` VALUES (708, 12, 3, '2023-07-18 10:45:23', '2023-07-18 10:45:23', 0);

-- ----------------------------
-- Table structure for sys_user
-- ----------------------------
DROP TABLE IF EXISTS `sys_user`;
CREATE TABLE `sys_user`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '会员id',
  `username` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '用户名',
  `password` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '密码',
  `name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '姓名',
  `phone` varchar(11) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '手机',
  `head_url` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '头像地址',
  `dept_id` bigint NULL DEFAULT NULL COMMENT '部门id',
  `post_id` bigint NULL DEFAULT NULL COMMENT '岗位id',
  `description` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '描述',
  `status` tinyint NULL DEFAULT NULL COMMENT '状态（1：正常 0：停用）',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `is_deleted` tinyint NOT NULL DEFAULT 0 COMMENT '删除标记（0:不可用 1:可用）',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `idx_username`(`username` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 7 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '用户表' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of sys_user
-- ----------------------------
INSERT INTO `sys_user` VALUES (1, 'admin', '96e79218965eb72c92a549dd5a330112', 'admin', '15099909888', 'http://r61cnlsfq.hn-bkt.clouddn.com/7daa4595-dfde-45da-8513-c5c2b81d20cc', 1021, 5, NULL, 1, '2021-05-31 18:08:43', '2022-05-25 11:34:25', 0);
INSERT INTO `sys_user` VALUES (2, 'wangqq', '96e79218965eb72c92a549dd5a330112', '王倩倩', '15010546381', 'http://r61cnlsfq.hn-bkt.clouddn.com/b09b3467-3d99-437a-bd2e-dd8c9be92bb8', 1022, 6, NULL, 1, '2022-02-08 10:35:38', '2023-05-24 16:51:22', 0);
INSERT INTO `sys_user` VALUES (3, 'wanggang', '96e79218965eb72c92a549dd5a330112', '王刚', '18909098909', NULL, 1024, 5, NULL, 1, '2022-05-24 11:05:40', '2023-04-21 11:29:34', 0);
INSERT INTO `sys_user` VALUES (4, 'ceshi', 'e10adc3949ba59abbe56e057f20f883e', 'ceshi', '17796639675', NULL, 1022, 6, NULL, 1, '2023-05-24 18:20:43', '2023-05-24 18:20:43', 0);
INSERT INTO `sys_user` VALUES (5, 'ceshi2', 'e10adc3949ba59abbe56e057f20f883e', 'ceshi2', '17796639677', NULL, 1024, 6, NULL, 1, '2023-05-24 18:26:08', '2023-05-24 18:26:08', 0);
INSERT INTO `sys_user` VALUES (6, 'ceshiyonghu', '96e79218965eb72c92a549dd5a330112', 'ceshiyonghu', '12345678910', NULL, 1, 9, NULL, 1, '2023-05-31 18:01:06', '2023-05-31 18:01:06', 0);

-- ----------------------------
-- Table structure for sys_user_role
-- ----------------------------
DROP TABLE IF EXISTS `sys_user_role`;
CREATE TABLE `sys_user_role`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键id',
  `role_id` bigint NOT NULL DEFAULT 0 COMMENT '角色id',
  `user_id` bigint NOT NULL DEFAULT 0 COMMENT '用户id',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `is_deleted` tinyint NOT NULL DEFAULT 0 COMMENT '删除标记（0:不可用 1:可用）',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_role_id`(`role_id` ASC) USING BTREE,
  INDEX `idx_admin_id`(`user_id` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 17 CHARACTER SET = utf8mb3 COLLATE = utf8mb3_general_ci COMMENT = '用户角色' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of sys_user_role
-- ----------------------------
INSERT INTO `sys_user_role` VALUES (1, 3, 3, '2023-04-21 11:25:15', '2023-04-21 11:25:15', 0);
INSERT INTO `sys_user_role` VALUES (2, 3, 5, '2023-05-26 09:03:08', '2023-05-26 09:04:14', 1);
INSERT INTO `sys_user_role` VALUES (3, 1, 5, '2023-05-26 09:04:14', '2023-05-26 09:04:23', 1);
INSERT INTO `sys_user_role` VALUES (4, 2, 5, '2023-05-26 09:04:15', '2023-05-26 09:04:23', 1);
INSERT INTO `sys_user_role` VALUES (5, 3, 5, '2023-05-26 09:04:15', '2023-05-26 09:04:23', 1);
INSERT INTO `sys_user_role` VALUES (6, 3, 5, '2023-05-26 09:04:24', '2023-05-26 09:04:24', 0);
INSERT INTO `sys_user_role` VALUES (7, 1, 5, '2023-05-26 09:04:24', '2023-05-26 09:04:24', 0);
INSERT INTO `sys_user_role` VALUES (8, 2, 5, '2023-05-26 09:04:24', '2023-05-26 09:04:24', 0);
INSERT INTO `sys_user_role` VALUES (9, 1, 1, '2023-05-27 11:15:18', '2023-05-31 16:01:33', 1);
INSERT INTO `sys_user_role` VALUES (10, 2, 1, '2023-05-27 11:15:18', '2023-05-31 16:01:33', 1);
INSERT INTO `sys_user_role` VALUES (11, 1, 1, '2023-05-31 16:01:47', '2023-05-31 16:01:47', 0);
INSERT INTO `sys_user_role` VALUES (12, 2, 1, '2023-05-31 16:01:47', '2023-05-31 16:01:47', 0);
INSERT INTO `sys_user_role` VALUES (13, 2, 6, '2023-05-31 18:06:57', '2023-05-31 18:09:53', 1);
INSERT INTO `sys_user_role` VALUES (14, 12, 6, '2023-05-31 18:09:53', '2023-05-31 18:10:45', 1);
INSERT INTO `sys_user_role` VALUES (15, 12, 6, '2023-05-31 18:10:45', '2023-05-31 18:10:45', 0);
INSERT INTO `sys_user_role` VALUES (16, 2, 6, '2023-05-31 18:10:45', '2023-05-31 18:10:45', 0);

SET FOREIGN_KEY_CHECKS = 1;
