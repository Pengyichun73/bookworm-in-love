package com.peng.tingshu.user.service;

import com.peng.tingshu.album.client.AlbumInfoFeignClient;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.result.Result;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class PurchasedContentService {
    private static final String PURCHASES = "SELECT '1001' AS itemType,album_id AS albumId,album_id AS itemId,order_no AS orderNo,create_time AS purchasedAt FROM user_paid_album WHERE user_id=? AND is_deleted=0 UNION ALL SELECT '1002',album_id,track_id,order_no,create_time FROM user_paid_track WHERE user_id=? AND is_deleted=0";
    private final JdbcTemplate jdbc;
    private final AlbumInfoFeignClient albums;

    public PurchasedContentService(JdbcTemplate jdbc, AlbumInfoFeignClient albums) {
        this.jdbc = jdbc;
        this.albums = albums;
    }

    public Map<String, Object> page(Long userId, int page, int size) {
        if (page < 1 || size < 1 || size > 100 || (long) page * size > 10000) {
            throw new GuiguException(400, "已购分页参数无效");
        }
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM (" + PURCHASES + ") p", Long.class, userId, userId);
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM (" + PURCHASES + ") p ORDER BY purchasedAt DESC,itemType,itemId DESC LIMIT ? OFFSET ?", userId, userId, size, (page - 1) * size);
        if (!rows.isEmpty()) {
            var ids = rows.stream().map(row -> ((Number) row.get("albumId")).longValue()).distinct().toList();
            var albumMap = data(albums.getAlbumInfoListByIds(ids)).stream().collect(Collectors.toMap(item -> item.getId(), Function.identity()));
            var trackIds = rows.stream().filter(row -> "1002".equals(row.get("itemType")))
                    .map(row -> ((Number) row.get("itemId")).longValue()).distinct().toList();
            var trackMap = trackIds.isEmpty() ? Map.<Long, com.peng.tingshu.vo.album.TrackListVo>of()
                    : data(albums.getTrackListByIds(trackIds)).stream().collect(Collectors.toMap(item -> item.getTrackId(), Function.identity()));
            for (var row : rows) {
                var album = albumMap.get(((Number) row.get("albumId")).longValue());
                var track = trackMap.get(((Number) row.get("itemId")).longValue());
                boolean available = album != null && "0301".equals(album.getStatus()) && "1".equals(album.getIsOpen())
                        && (!"1002".equals(row.get("itemType")) || track != null && "0501".equals(track.getStatus()) && "1".equals(track.getIsOpen()));
                row.put("title", "1002".equals(row.get("itemType")) ? track == null ? "已下架声音" : track.getTrackTitle()
                        : album == null ? "已下架专辑" : album.getAlbumTitle());
                row.put("available", available);
            }
        }
        return Map.of("records", rows, "total", total, "pages", (total + size - 1) / size, "current", page, "size", size);
    }

    private <T> T data(Result<T> result) {
        if (result == null || !Integer.valueOf(200).equals(result.getCode()) || result.getData() == null) {
            throw new GuiguException(503, "已购内容信息暂不可用");
        }
        return result.getData();
    }
}
