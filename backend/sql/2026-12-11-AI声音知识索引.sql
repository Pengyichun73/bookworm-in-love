-- Add public track knowledge to the versioned AI knowledge pipeline.
-- The source_state key is unique per source_kind, so no separate entity table is required.
USE tingshu_ai;

INSERT IGNORE INTO tingshu_ai.ai_kb_scan_cursor(source_kind)
VALUES ('track');

-- Existing rows are reconciled by the periodic track reconciliation scan.
-- No business table, entity, or API schema changes are required.
