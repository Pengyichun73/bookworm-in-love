-- 恋上听书：直播模块索引与约束
-- 依据：backend/直播功能实现分析与中间件需求.md
-- 执行前请备份；本脚本不修改任何业务数据。

USE `tingshu_live`;

-- 列表按状态与创建时间排序
ALTER TABLE `live_room`
    ADD INDEX `idx_status_create_time` (`status` ASC, `create_time` ASC) USING BTREE;

-- 推流流名全局唯一，避免并发建房生成重复流
-- 先确认重复数据，预期 0 行；有结果时先人工处理。
SELECT `stream_name`, COUNT(*) AS `dup_count`
FROM `live_room`
WHERE `stream_name` IS NOT NULL AND `stream_name` <> ''
GROUP BY `stream_name`
HAVING COUNT(*) > 1;

ALTER TABLE `live_room`
    ADD UNIQUE INDEX `uniq_stream_name` (`stream_name` ASC) USING BTREE;
