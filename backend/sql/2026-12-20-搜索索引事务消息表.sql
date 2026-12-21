-- 搜索索引通知的事务 Outbox。
-- 需要分别在 tingshu_album 与 tingshu_user 数据库执行；不要跨库共用此表。
-- 代码默认关闭 search.index-outbox.enabled，完成两库迁移并确认配置后再开启。

CREATE TABLE IF NOT EXISTS tingshu_album.search_index_outbox (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  exchange_name VARCHAR(128) NOT NULL,
  routing_key VARCHAR(128) NOT NULL,
  entity_id BIGINT NOT NULL,
  state VARCHAR(20) NOT NULL DEFAULT 'pending',
  attempts INT NOT NULL DEFAULT 0,
  retry_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  lease_token VARCHAR(36) DEFAULT NULL,
  lease_until DATETIME(6) DEFAULT NULL,
  last_error VARCHAR(100) DEFAULT NULL,
  trace_id VARCHAR(64) DEFAULT NULL,
  create_time DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  KEY idx_search_outbox_work (state, retry_at, id),
  KEY idx_search_outbox_entity (entity_id, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS tingshu_user.search_index_outbox (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  exchange_name VARCHAR(128) NOT NULL,
  routing_key VARCHAR(128) NOT NULL,
  entity_id BIGINT NOT NULL,
  state VARCHAR(20) NOT NULL DEFAULT 'pending',
  attempts INT NOT NULL DEFAULT 0,
  retry_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  lease_token VARCHAR(36) DEFAULT NULL,
  lease_until DATETIME(6) DEFAULT NULL,
  last_error VARCHAR(100) DEFAULT NULL,
  trace_id VARCHAR(64) DEFAULT NULL,
  create_time DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  KEY idx_search_outbox_work (state, retry_at, id),
  KEY idx_search_outbox_entity (entity_id, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
