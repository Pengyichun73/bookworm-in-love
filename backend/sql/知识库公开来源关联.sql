USE tingshu_ai;
SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='tingshu_ai' AND table_name='ai_kb_document' AND column_name='source_album_id'), 'SELECT 1', 'ALTER TABLE ai_kb_document ADD COLUMN source_album_id bigint DEFAULT NULL');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='tingshu_ai' AND table_name='ai_kb_document' AND column_name='source_track_id'), 'SELECT 1', 'ALTER TABLE ai_kb_document ADD COLUMN source_track_id bigint DEFAULT NULL');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
