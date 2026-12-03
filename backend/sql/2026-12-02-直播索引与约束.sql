-- 恋上听书：直播模块索引与约束
-- 依据：backend/直播功能实现分析与中间件需求.md
-- 执行前请备份；本脚本不修改任何业务数据。

USE `tingshu_live`;

-- 列表按状态与创建时间排序
SET @live_index_sql = IF(
    EXISTS(SELECT 1 FROM information_schema.statistics
           WHERE table_schema = DATABASE() AND table_name = 'live_room'
             AND index_name = 'idx_status_create_time'),
    'SELECT 1',
    'ALTER TABLE `live_room` ADD INDEX `idx_status_create_time` (`status`, `create_time`)'
);
PREPARE live_index_statement FROM @live_index_sql;
EXECUTE live_index_statement;
DEALLOCATE PREPARE live_index_statement;

-- 已初始化房间的推流流名全局唯一，无状态历史样例不参与约束
-- 先确认重复数据，预期 0 行；有结果时先人工处理。
SELECT `stream_name`, COUNT(*) AS `dup_count`
FROM `live_room`
WHERE `status` IS NOT NULL AND `stream_name` IS NOT NULL AND `stream_name` <> ''
GROUP BY `stream_name`
HAVING COUNT(*) > 1;

SET @live_index_sql = IF(
    EXISTS(SELECT 1 FROM information_schema.statistics
           WHERE table_schema = DATABASE() AND table_name = 'live_room'
             AND index_name = 'uniq_stream_name'),
    'SELECT 1',
    'ALTER TABLE `live_room` ADD UNIQUE INDEX `uniq_stream_name` ((CASE WHEN `status` IS NOT NULL THEN NULLIF(`stream_name`, '''') ELSE NULL END))'
);
PREPARE live_index_statement FROM @live_index_sql;
EXECUTE live_index_statement;
DEALLOCATE PREPARE live_index_statement;
