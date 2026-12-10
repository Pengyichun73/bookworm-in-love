USE tingshu_album;

SET @ddl = IF((SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='album_info' AND column_name='theme_color')=0, 'ALTER TABLE album_info ADD COLUMN theme_color VARCHAR(16) NULL', 'SELECT 1');
PREPARE statement FROM @ddl; EXECUTE statement; DEALLOCATE PREPARE statement;
SET @ddl = IF((SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='album_info' AND column_name='sticky_color')=0, 'ALTER TABLE album_info ADD COLUMN sticky_color VARCHAR(16) NULL', 'SELECT 1');
PREPARE statement FROM @ddl; EXECUTE statement; DEALLOCATE PREPARE statement;
SET @ddl = IF((SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='track_info' AND column_name='theme_color')=0, 'ALTER TABLE track_info ADD COLUMN theme_color VARCHAR(16) NULL', 'SELECT 1');
PREPARE statement FROM @ddl; EXECUTE statement; DEALLOCATE PREPARE statement;
SET @ddl = IF((SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='track_info' AND column_name='sticky_color')=0, 'ALTER TABLE track_info ADD COLUMN sticky_color VARCHAR(16) NULL', 'SELECT 1');
PREPARE statement FROM @ddl; EXECUTE statement; DEALLOCATE PREPARE statement;
SET @ddl = IF((SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='track_info' AND column_name='canvas_url')=0, 'ALTER TABLE track_info ADD COLUMN canvas_url VARCHAR(512) NULL', 'SELECT 1');
PREPARE statement FROM @ddl; EXECUTE statement; DEALLOCATE PREPARE statement;
SET @ddl = IF((SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='track_info' AND column_name='canvas_type')=0, 'ALTER TABLE track_info ADD COLUMN canvas_type VARCHAR(16) NULL', 'SELECT 1');
PREPARE statement FROM @ddl; EXECUTE statement; DEALLOCATE PREPARE statement;
SET @ddl = IF((SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='track_info' AND column_name='canvas_poster_url')=0, 'ALTER TABLE track_info ADD COLUMN canvas_poster_url VARCHAR(512) NULL', 'SELECT 1');
PREPARE statement FROM @ddl; EXECUTE statement; DEALLOCATE PREPARE statement;
SET @ddl = IF((SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='track_info' AND column_name='canvas_loop_mode')=0, 'ALTER TABLE track_info ADD COLUMN canvas_loop_mode VARCHAR(16) NULL', 'SELECT 1');
PREPARE statement FROM @ddl; EXECUTE statement; DEALLOCATE PREPARE statement;
