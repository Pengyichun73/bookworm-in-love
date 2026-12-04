USE tingshu_ai;
SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='tingshu_ai' AND table_name='ai_kb_document' AND column_name='owner_user_id'), 'SELECT 1', 'ALTER TABLE ai_kb_document ADD COLUMN owner_user_id bigint DEFAULT NULL');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema='tingshu_ai' AND table_name='ai_kb_document' AND index_name='idx_kb_owner'), 'SELECT 1', 'CREATE INDEX idx_kb_owner ON ai_kb_document(owner_user_id,status,is_deleted)');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
