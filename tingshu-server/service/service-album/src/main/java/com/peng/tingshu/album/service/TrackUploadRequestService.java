package com.peng.tingshu.album.service;

import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.util.AuthContextHolder;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
public class TrackUploadRequestService {
    private final JdbcTemplate jdbc;
    private final StringRedisTemplate redis;

    public TrackUploadRequestService(JdbcTemplate jdbc, StringRedisTemplate redis) {
        this.jdbc = jdbc;
        this.redis = redis;
    }

    private Long owner() {
        Long id = AuthContextHolder.getUserId();
        if (id == null) throw new GuiguException(401, "请先登录");
        return id;
    }

    private void validate(String requestId) {
        if (!requestId.matches("[a-zA-Z0-9_-]{1,100}")) throw new GuiguException(400, "上传请求标识无效");
    }

    public void begin(String requestId) {
        if (requestId == null) return;
        validate(requestId);
        try {
            jdbc.update("INSERT INTO track_upload_request(user_id,request_id,status) VALUES (?,?,'unknown')", owner(), requestId);
        } catch (DuplicateKeyException duplicate) {
            throw new GuiguException(409, "上传请求已存在，请先核对原请求，避免重复上传");
        }
    }

    public void uploaded(String requestId, String mediaFileId) {
        if (requestId == null) return;
        if (mediaFileId == null || mediaFileId.isBlank() || jdbc.update("""
                UPDATE track_upload_request SET media_file_id=?,status='uploaded'
                WHERE user_id=? AND request_id=? AND status='unknown'
                """, mediaFileId, owner(), requestId) != 1) throw new GuiguException(503, "上传结果待核对");
    }

    public void failedBeforeCommit(String requestId) {
        if (requestId != null) jdbc.update("""
                UPDATE track_upload_request SET status='failed'
                WHERE user_id=? AND request_id=? AND status='unknown'
                """, owner(), requestId);
    }

    public Map<String, Object> result(String requestId, String mediaFileId) {
        Long userId = owner();
        boolean registered = requestId != null;
        if (registered) {
            validate(requestId);
            var rows = jdbc.queryForList("""
                    SELECT media_file_id,status FROM track_upload_request WHERE user_id=? AND request_id=?
                    """, userId, requestId);
            if (rows.isEmpty()) return Map.of("status", "unknown");
            var row = rows.getFirst();
            if (mediaFileId != null && !mediaFileId.equals(row.get("media_file_id")))
                return Map.of("status", "unknown");
            if ("failed".equals(row.get("status"))) return Map.of("status", "failed");
            mediaFileId = (String) row.get("media_file_id");
        }
        if (mediaFileId == null || mediaFileId.isBlank()) return Map.of("status", "unknown");
        var tracks = jdbc.queryForList("""
                SELECT id AS trackId,album_id AS albumId,track_title AS trackTitle FROM track_info
                WHERE user_id=? AND media_file_id=? AND is_deleted=0
                """, userId, mediaFileId);
        if (!tracks.isEmpty()) return Map.of("status", tracks.size() == 1 ? "saved" : "multiple",
                "mediaFileId", mediaFileId, "tracks", tracks);
        boolean valid = userId.toString().equals(redis.opsForValue().get("vod:upload:owner:" + mediaFileId));
        if (!registered && !valid) return Map.of("status", "unknown");
        return Map.of("status", "uploaded", "mediaFileId", mediaFileId, "ownerCredentialValid", valid);
    }
}
