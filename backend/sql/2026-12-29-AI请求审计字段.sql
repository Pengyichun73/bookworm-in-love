USE tingshu_ai;

SET @ddl = IF(EXISTS(
    SELECT 1 FROM information_schema.columns
    WHERE table_schema='tingshu_ai' AND table_name='ai_kb_request_metric' AND column_name='route_code'
), 'SELECT 1', 'ALTER TABLE ai_kb_request_metric ADD COLUMN route_code varchar(64) DEFAULT NULL');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = IF(EXISTS(
    SELECT 1 FROM information_schema.columns
    WHERE table_schema='tingshu_ai' AND table_name='ai_kb_request_metric' AND column_name='outcome_code'
), 'SELECT 1', 'ALTER TABLE ai_kb_request_metric ADD COLUMN outcome_code varchar(32) DEFAULT NULL');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = IF(EXISTS(
    SELECT 1 FROM information_schema.columns
    WHERE table_schema='tingshu_ai' AND table_name='ai_kb_request_metric' AND column_name='stage_json'
), 'SELECT 1', 'ALTER TABLE ai_kb_request_metric ADD COLUMN stage_json json DEFAULT NULL');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = IF(EXISTS(
    SELECT 1 FROM information_schema.columns
    WHERE table_schema='tingshu_ai' AND table_name='ai_kb_request_metric' AND column_name='evidence_version'
), 'SELECT 1', 'ALTER TABLE ai_kb_request_metric ADD COLUMN evidence_version varchar(2048) DEFAULT NULL');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = IF(EXISTS(
    SELECT 1 FROM information_schema.statistics
    WHERE table_schema='tingshu_ai' AND table_name='ai_kb_request_metric' AND index_name='idx_ai_request_route_time'
), 'SELECT 1', 'CREATE INDEX idx_ai_request_route_time ON ai_kb_request_metric(route_code,create_time,id)');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
