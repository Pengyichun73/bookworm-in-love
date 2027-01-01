USE tingshu_album;

-- 仅登记本人上传请求与 VOD 媒体编号，不持久化文件、播放链接或临时凭据。
CREATE TABLE IF NOT EXISTS track_upload_request (
    user_id bigint NOT NULL,
    request_id varchar(100) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    media_file_id varchar(200) DEFAULT NULL,
    status varchar(20) NOT NULL,
    create_time timestamp(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (user_id, request_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
