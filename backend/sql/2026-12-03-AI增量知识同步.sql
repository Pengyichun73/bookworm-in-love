USE tingshu_ai;
CREATE TABLE IF NOT EXISTS ai_kb_source_state (
  source_kind varchar(20) NOT NULL,
  source_id bigint NOT NULL,
  desired_revision bigint DEFAULT NULL,
  active_revision bigint DEFAULT NULL,
  content_hash char(64) DEFAULT NULL,
  withdrawn tinyint NOT NULL DEFAULT 0,
  source_time datetime(6) NOT NULL,
  synced_at datetime(6) DEFAULT NULL,
  legacy_cleanup_state varchar(20) NOT NULL DEFAULT 'pending',
  legacy_cleanup_attempts int NOT NULL DEFAULT 0,
  PRIMARY KEY(source_kind,source_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS ai_kb_revision (
  id bigint NOT NULL AUTO_INCREMENT PRIMARY KEY,
  source_kind varchar(20) NOT NULL,
  source_id bigint NOT NULL,
  title varchar(200) NOT NULL,
  content_hash char(64) NOT NULL,
  embedding_key varchar(200) NOT NULL,
  withdrawn tinyint NOT NULL DEFAULT 0,
  state varchar(20) NOT NULL DEFAULT 'pending',
  attempts int NOT NULL DEFAULT 0,
  retry_at datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  lease_token varchar(36) DEFAULT NULL,
  lease_until datetime(6) DEFAULT NULL,
  last_error varchar(100) DEFAULT NULL,
  cleanup_state varchar(20) NOT NULL DEFAULT 'pending',
  cleanup_attempts int NOT NULL DEFAULT 0,
  cleanup_after datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  activated_at datetime(6) DEFAULT NULL,
  sync_lag_ms bigint DEFAULT NULL,
  initial_load tinyint NOT NULL DEFAULT 0,
  ready_duration_ms bigint DEFAULT NULL,
  create_time datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  KEY idx_revision_work(state,retry_at,id),
  KEY idx_revision_cleanup(cleanup_state,cleanup_after,id),
  KEY idx_revision_source(source_kind,source_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS ai_kb_revision_chunk (
  id bigint NOT NULL AUTO_INCREMENT PRIMARY KEY,
  revision_id bigint NOT NULL,
  chunk_no int NOT NULL,
  content text NOT NULL,
  content_hash char(64) NOT NULL,
  point_id char(36) NOT NULL,
  UNIQUE KEY uk_revision_chunk(revision_id,chunk_no),
  UNIQUE KEY uk_revision_point(point_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS ai_kb_vector_cache (
  cache_key char(64) NOT NULL PRIMARY KEY,
  vector_json mediumtext NOT NULL,
  create_time datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS ai_kb_scan_cursor (
  source_kind varchar(20) NOT NULL PRIMARY KEY,
  cursor_time datetime(6) NOT NULL DEFAULT '1970-01-01 00:00:00',
  cursor_id bigint NOT NULL DEFAULT 0,
  upper_time datetime(6) DEFAULT NULL,
  lease_token varchar(36) DEFAULT NULL,
  lease_until datetime(6) DEFAULT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS ai_kb_metric_daily (
  metric_day date NOT NULL,
  metric_name varchar(64) NOT NULL,
  metric_value decimal(24,10) NOT NULL DEFAULT 0,
  PRIMARY KEY(metric_day,metric_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS ai_kb_request_metric (
  id bigint NOT NULL AUTO_INCREMENT PRIMARY KEY,
  trace_id varchar(64) DEFAULT NULL,
  duration_ms bigint NOT NULL,
  retrieval_mode varchar(20) DEFAULT NULL,
  citation_count int NOT NULL DEFAULT 0,
  provider_calls int NOT NULL DEFAULT 0,
  reported_tokens bigint NOT NULL DEFAULT 0,
  usage_complete tinyint NOT NULL,
  estimated_cost decimal(20,10) DEFAULT NULL,
  create_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_ai_request_time(create_time,id),
  KEY idx_ai_request_trace(trace_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema='tingshu_ai' AND table_name='ai_kb_document' AND index_name='idx_kb_update_id'), 'SELECT 1', 'CREATE INDEX idx_kb_update_id ON tingshu_ai.ai_kb_document(update_time,id)');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

USE tingshu_album;
CREATE TABLE IF NOT EXISTS ai_content_outbox (
  id bigint NOT NULL AUTO_INCREMENT PRIMARY KEY,
  album_id bigint NOT NULL,
  state varchar(20) NOT NULL DEFAULT 'pending',
  attempts int NOT NULL DEFAULT 0,
  retry_at datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  lease_token varchar(36) DEFAULT NULL,
  lease_until datetime(6) DEFAULT NULL,
  last_error varchar(100) DEFAULT NULL,
  trace_id varchar(64) DEFAULT NULL,
  create_time datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  KEY idx_outbox_work(state,retry_at,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema='tingshu_album' AND table_name='album_info' AND index_name='idx_ai_update_id'), 'SELECT 1', 'CREATE INDEX idx_ai_update_id ON tingshu_album.album_info(update_time,id)');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
