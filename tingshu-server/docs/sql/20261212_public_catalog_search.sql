-- 公共曲库检索模型。执行前请在业务低峰期备份 track_info。
-- track_title 保留兼容历史展示值，track_name 只保存规范化歌曲名。
-- 脚本可重复执行；DDL 前通过 information_schema 判断列和索引是否已经存在。
USE tingshu_album;

SET @track_name_column_exists = (
    SELECT COUNT(*)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'track_info'
      AND column_name = 'track_name'
);
SET @track_name_column_sql = IF(
    @track_name_column_exists = 0,
    'ALTER TABLE track_info ADD COLUMN track_name VARCHAR(255) NULL COMMENT ''规范化歌曲名，不含歌手署名''',
    'SELECT 1'
);
PREPARE track_name_column_stmt FROM @track_name_column_sql;
EXECUTE track_name_column_stmt;
DEALLOCATE PREPARE track_name_column_stmt;

UPDATE track_info
SET track_name = TRIM(SUBSTRING_INDEX(track_title, ' — ', 1))
WHERE track_name IS NULL OR track_name = '';

SET @track_name_index_exists = (
    SELECT COUNT(*)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'track_info'
      AND index_name = 'idx_track_public_name'
);
SET @track_name_index_sql = IF(
    @track_name_index_exists = 0,
    'CREATE INDEX idx_track_public_name ON track_info (track_name, is_open, status, is_deleted)',
    'SELECT 1'
);
PREPARE track_name_index_stmt FROM @track_name_index_sql;
EXECUTE track_name_index_stmt;
DEALLOCATE PREPARE track_name_index_stmt;

CREATE TABLE IF NOT EXISTS track_performer (
    id BIGINT NOT NULL AUTO_INCREMENT,
    track_id BIGINT NOT NULL,
    performer_name VARCHAR(255) NOT NULL,
    performer_normalized VARCHAR(255) NOT NULL,
    performer_role VARCHAR(32) NOT NULL DEFAULT 'primary',
    sort_no INT NOT NULL DEFAULT 0,
    source VARCHAR(32) NOT NULL DEFAULT 'manual',
    is_deleted TINYINT NOT NULL DEFAULT 0,
    create_time DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_time DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_track_performer (track_id, performer_normalized, performer_role),
    KEY idx_performer_lookup (performer_normalized, is_deleted, track_id),
    CONSTRAINT fk_track_performer_track FOREIGN KEY (track_id) REFERENCES track_info(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='歌曲与歌手的多对多署名关系';
