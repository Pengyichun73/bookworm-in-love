USE tingshu_album;
CREATE TABLE IF NOT EXISTS track_transcript_revision (
  id bigint NOT NULL AUTO_INCREMENT PRIMARY KEY,
  track_id bigint NOT NULL,
  media_file_id varchar(200) NOT NULL,
  submitter_id bigint NOT NULL,
  format varchar(10) NOT NULL,
  source_name varchar(200) NOT NULL,
  raw_content mediumtext NOT NULL,
  cues_json mediumtext NOT NULL,
  content_hash char(64) NOT NULL,
  status varchar(20) NOT NULL DEFAULT 'pending',
  reviewer_id bigint DEFAULT NULL,
  review_reason varchar(500) DEFAULT NULL,
  create_time datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  update_time datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  UNIQUE KEY uk_transcript_submission(track_id,media_file_id,submitter_id,content_hash),
  KEY idx_transcript_review(status,id),
  KEY idx_transcript_track(track_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS track_transcript_publication (
  track_id bigint NOT NULL PRIMARY KEY,
  revision_id bigint DEFAULT NULL,
  update_time datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  KEY idx_transcript_changes(update_time,track_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
