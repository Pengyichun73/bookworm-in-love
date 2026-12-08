-- 部署新版本前执行；只新增可空字段，不修改旧数据。可重复执行。
USE tingshu_album;
SET @ddl = IF((SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='album_info' AND column_name='hero_bg_url')=0, 'ALTER TABLE album_info ADD COLUMN hero_bg_url VARCHAR(512) NULL', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @ddl = IF((SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='album_info' AND column_name='hero_bg_type')=0, 'ALTER TABLE album_info ADD COLUMN hero_bg_type VARCHAR(16) NULL', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
USE tingshu_user;
SET @ddl = IF((SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='user_info' AND column_name='hero_bg_url')=0, 'ALTER TABLE user_info ADD COLUMN hero_bg_url VARCHAR(512) NULL', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @ddl = IF((SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='user_info' AND column_name='hero_bg_type')=0, 'ALTER TABLE user_info ADD COLUMN hero_bg_type VARCHAR(16) NULL', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
