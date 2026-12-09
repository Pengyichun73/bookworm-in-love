package com.peng.tingshu.user.service;

import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.vo.user.CreatorPageVo;
import com.peng.tingshu.vo.user.PublicCreatorVo;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

@Service
@org.springframework.transaction.annotation.Transactional(readOnly = true, timeout = 5)
public class PublicCreatorService {
    private final JdbcTemplate jdbc;
    private final String catalog;
    private static final String ACTIVE = "u.is_deleted=0 AND u.status='1'";
    private static final String VISIBLE = "a.is_deleted=0 AND a.is_open='1' AND a.status='0301'";
    private static final String TRACK_VISIBLE = "t.is_deleted=0 AND t.is_open='1' AND t.status='0501'";

    public PublicCreatorService(JdbcTemplate jdbc, @Value("${creator.catalog-schema:tingshu_album}") String schema) {
        if (!schema.matches("[a-zA-Z0-9_]{1,64}")) throw new IllegalArgumentException("Invalid creator catalog schema");
        this.jdbc = jdbc;
        this.catalog = "`" + schema + "`.";
    }

    private String scope() {
        return " FROM user_info u JOIN " + catalog + "album_info a ON a.user_id=u.id AND " + VISIBLE
                + " WHERE " + ACTIVE;
    }

    private String columns() {
        return "SELECT u.id,u.nickname,u.avatar_url,u.intro,u.hero_bg_url,u.hero_bg_type,COUNT(DISTINCT a.id) AS album_count,"
                + "COALESCE(SUM((SELECT MAX(s.stat_num) FROM " + catalog + "album_stat s WHERE s.album_id=a.id AND s.stat_type='0401' AND s.is_deleted=0)),0) AS play_count,"
                + "COALESCE(SUM((SELECT COUNT(*) FROM " + catalog + "track_info t WHERE t.album_id=a.id AND " + TRACK_VISIBLE + ")),0) AS track_count";
    }

    public CreatorPageVo search(String keyword, int page, int size) {
        return search(keyword, page, size, false);
    }

    public CreatorPageVo searchForAssistant(String keyword) {
        if (keyword != null && !keyword.isBlank()) {
            var exact = search(keyword, 1, 5, true);
            if (exact.total() > 0) return exact;
        }
        return search(keyword, 1, 5, false);
    }

    private CreatorPageVo search(String keyword, int page, int size, boolean exact) {
        validatePage(page, size);
        String query = keyword == null ? "" : keyword.trim();
        if (query.length() > 80) throw new GuiguException(400, "创作者关键词不能超过80字");
        String filter = query.isEmpty() ? "" : exact ? " AND u.nickname=?" : " AND u.nickname LIKE ? ESCAPE '!'";
        List<Object> params = new ArrayList<>();
        if (!query.isEmpty()) params.add(exact ? query : "%" + query.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%");
        Long total = jdbc.queryForObject("SELECT COUNT(DISTINCT u.id)" + scope() + filter, Long.class, params.toArray());
        params.add(size);
        params.add((page - 1) * size);
        var pageRows = jdbc.queryForList("SELECT u.id,u.nickname,u.avatar_url,u.intro,u.hero_bg_url,u.hero_bg_type,COUNT(DISTINCT a.id) AS album_count,"
                + "COALESCE(SUM(s.play_count),0) AS play_count FROM user_info u JOIN " + catalog + "album_info a ON a.user_id=u.id AND " + VISIBLE
                + " LEFT JOIN (SELECT album_id,MAX(stat_num) AS play_count FROM " + catalog
                + "album_stat WHERE stat_type='0401' AND is_deleted=0 GROUP BY album_id) s ON s.album_id=a.id"
                + " WHERE " + ACTIVE + filter + " GROUP BY u.id ORDER BY play_count DESC,album_count DESC,u.id ASC LIMIT ? OFFSET ?", params.toArray());
        Map<Long, Long> trackCounts = new HashMap<>();
        if (!pageRows.isEmpty()) {
            var identities = pageRows.stream().map(row -> ((Number) row.get("id")).longValue()).toList();
            String placeholders = String.join(",", java.util.Collections.nCopies(identities.size(), "?"));
            jdbc.query("SELECT a.user_id,COUNT(*) AS track_count FROM " + catalog + "album_info a JOIN " + catalog
                    + "track_info t ON t.album_id=a.id AND " + TRACK_VISIBLE + " WHERE " + VISIBLE
                    + " AND a.user_id IN (" + placeholders + ") GROUP BY a.user_id", row -> {
                trackCounts.put(row.getLong("user_id"), row.getLong("track_count"));
            }, identities.toArray());
        }
        var records = pageRows.stream().map(row -> {
            long identity = ((Number) row.get("id")).longValue();
            return new PublicCreatorVo(identity, (String) row.get("nickname"), (String) row.get("avatar_url"), (String) row.get("intro"),
                    ((Number) row.get("album_count")).longValue(), trackCounts.getOrDefault(identity, 0L), ((Number) row.get("play_count")).longValue(), (String) row.get("hero_bg_url"), (String) row.get("hero_bg_type"));
        }).toList();
        return new CreatorPageVo(records, total, page, size, (total + size - 1) / size);
    }

    public PublicCreatorVo profile(long id) {
        if (id <= 0) throw new GuiguException(400, "创作者编号无效");
        var rows = jdbc.query(columns() + scope() + " AND u.id=? GROUP BY u.id",
                (row, index) -> new PublicCreatorVo(row.getLong("id"), row.getString("nickname"), row.getString("avatar_url"), row.getString("intro"),
                        row.getLong("album_count"), row.getLong("track_count"), row.getLong("play_count"), row.getString("hero_bg_url"), row.getString("hero_bg_type")), id);
        if (rows.isEmpty()) throw new GuiguException(404, "创作者不存在或暂无公开作品");
        return rows.get(0);
    }

    public Map<String, Object> albums(long id, int page, int size) {
        validatePage(page, size);
        long albumCount = publicAlbumCount(id);
        var records = jdbc.queryForList("SELECT a.id,a.album_title AS albumTitle,a.cover_url AS coverUrl,a.album_intro AS albumIntro,"
                + "a.pay_type AS payType,a.price_type AS priceType,a.create_time AS createTime,"
                + "(SELECT COUNT(*) FROM " + catalog + "track_info t WHERE t.album_id=a.id AND " + TRACK_VISIBLE + ") AS includeTrackCount FROM "
                + catalog + "album_info a WHERE a.user_id=? AND " + VISIBLE + " ORDER BY a.create_time DESC,a.id DESC LIMIT ? OFFSET ?", id, size, (page - 1) * size);
        return Map.of("records", records, "total", albumCount, "current", page, "size", size, "pages", (albumCount + size - 1) / size);
    }

    public List<Map<String, Object>> popularTracks(long id) {
        publicAlbumCount(id);
        return jdbc.queryForList("SELECT t.id AS trackId,t.track_title AS trackTitle,t.media_duration AS mediaDuration,"
                + "COALESCE(NULLIF(t.cover_url,''),a.cover_url) AS coverUrl,a.id AS albumId,a.album_title AS albumTitle,a.pay_type AS payType,"
                + "a.price_type AS priceType,COALESCE(MAX(s.stat_num),0) AS playCount FROM " + catalog + "track_info t JOIN " + catalog
                + "album_info a ON a.id=t.album_id LEFT JOIN " + catalog + "track_stat s ON s.track_id=t.id AND s.stat_type='0701' AND s.is_deleted=0"
                + " WHERE a.user_id=? AND " + VISIBLE + " AND " + TRACK_VISIBLE
                + " GROUP BY t.id,a.id ORDER BY playCount DESC,t.id DESC LIMIT 10", id);
    }

    public Map<String, Object> searchTracks(String keyword, int page, int size) {
        validatePage(page, size);
        String title = keyword.strip();
        if (title.isEmpty() || title.length() > 80) throw new GuiguException(400, "声音关键词需为1～80字");
        String escaped = title.replace("!", "!!").replace("%", "!%").replace("_", "!_");
        var rows = jdbc.queryForList("SELECT t.id AS trackId,t.track_title AS trackTitle,t.media_duration AS mediaDuration,"
                + "COALESCE(NULLIF(t.cover_url,''),a.cover_url) AS coverUrl,a.id AS albumId,a.album_title AS albumTitle,"
                + "u.nickname AS creator,a.pay_type AS payType,a.price_type AS priceType,"
                + "CASE WHEN t.order_num>0 AND t.order_num<=a.tracks_for_free THEN 1 ELSE 0 END AS freePreview"
                + " FROM " + catalog + "track_info t JOIN " + catalog + "album_info a ON a.id=t.album_id"
                + " LEFT JOIN user_info u ON u.id=a.user_id AND " + ACTIVE
                + " WHERE " + TRACK_VISIBLE + " AND " + VISIBLE + " AND t.track_title LIKE ? ESCAPE '!'"
                + " ORDER BY (t.track_title=?) DESC,(t.track_title LIKE ? ESCAPE '!') DESC,t.track_title,t.id LIMIT ? OFFSET ?",
                "%" + escaped + "%", title, escaped + "%", size + 1, (page - 1) * size);
        return Map.of("records", rows.subList(0, Math.min(size, rows.size())), "hasMore", rows.size() > size);
    }

    private void validatePage(int page, int size) {
        if (page < 1 || size < 1 || size > 50 || (long) page * size > 10000) throw new GuiguException(400, "创作者分页参数无效");
    }

    private long publicAlbumCount(long id) {
        if (id <= 0) throw new GuiguException(400, "创作者编号无效");
        Long count = jdbc.queryForObject("SELECT COUNT(DISTINCT a.id)" + scope() + " AND u.id=?", Long.class, id);
        if (count == null || count == 0) throw new GuiguException(404, "创作者不存在或暂无公开作品");
        return count;
    }
}
