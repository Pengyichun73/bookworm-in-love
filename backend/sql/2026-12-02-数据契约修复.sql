-- 恋上听书：环境搭建导出数据契约修复
-- 依据：backend/环境搭建数据导出审查报告.md 第 4、5 节
-- 执行前请先备份；脚本按库切换，逐段执行。不包含任何业务数据变更。

-- ========== 1. tingshu_order：order_id 类型与实体 Long 对齐 ==========
USE `tingshu_order`;

ALTER TABLE `order_detail`
    MODIFY COLUMN `order_id` bigint NOT NULL COMMENT '订单id';

ALTER TABLE `order_derate`
    MODIFY COLUMN `order_id` bigint NOT NULL COMMENT '订单id';

-- 如存在历史非数字值，上面的 MODIFY 会失败并中止，需先人工核对后再执行。

-- ========== 2. tingshu_payment：把“假唯一索引”改成真唯一约束 ==========
USE `tingshu_payment`;

-- 先确认重复数据，预期 0 行；有结果时先人工处理重复订单号。
SELECT `order_no`, COUNT(*) AS `dup_count`
FROM `payment_info`
GROUP BY `order_no`
HAVING COUNT(*) > 1;

ALTER TABLE `payment_info`
    DROP INDEX `uniq_order_no`,
    ADD UNIQUE INDEX `uniq_order_no` (`order_no` ASC) USING BTREE;

-- ========== 3. tingshu_user：付费专辑幂等约束 ==========
USE `tingshu_user`;

-- 先确认重复数据，预期 0 行；有结果时先人工合并后再建唯一索引。
SELECT `user_id`, `album_id`, COUNT(*) AS `dup_count`
FROM `user_paid_album`
GROUP BY `user_id`, `album_id`
HAVING COUNT(*) > 1;

-- 原索引名 uniq_order_no 实际是普通索引；订单号唯一性由 order_info 保证，这里改为业务唯一键。
ALTER TABLE `user_paid_album`
    DROP INDEX `uniq_order_no`,
    ADD UNIQUE INDEX `uniq_user_album` (`user_id` ASC, `album_id` ASC) USING BTREE;

-- ========== 4. 说明：user_subscribe ==========
-- 该 MySQL 表当前无代码读写路径（订阅已迁移到 MongoDB 集合 userSubscribe_{userId}）。
-- 保留表结构不删除，避免影响历史导出比对；新接口不读写此表。
-- 如确认历史数据无需保留，可后续单独评估 DROP TABLE；本脚本不执行删除。

-- ========== 5. 说明：xxl_job_config / base_dic ==========
-- 实体存在但无 Mapper/Service 引用，当前为死代码；不补表。
-- 若后续启用调度配置或字典功能，再单独补 DDL。
