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

@Service
@org.springframework.transaction.annotation.Transactional(readOnly = true, timeout = 5)
public class PublicCreatorService {
    private final JdbcTemplate jdbc;
    private final String catalog;
    private static final String ACTIVE = "u.is_deleted=0 AND u.status='0801'";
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
        return "SELECT u.id,u.nickname,u.avatar_url,u.intro,COUNT(DISTINCT a.id) AS album_count,"
                + "COALESCE(SUM((SELECT MAX(s.stat_num) FROM " + catalog + "album_stat s WHERE s.album_id=a.id AND s.stat_type='0401' AND s.is_deleted=0)),0) AS play_count,"
                + "COALESCE(SUM((SELECT COUNT(*) FROM " + catalog + "track_info t WHERE t.album_id=a.id AND " + TRACK_VISIBLE + ")),0) AS track_count";
    }

    public CreatorPageVo search(String keyword, int page, int size) {
        validatePage(page, size);
        String query = keyword == null ? "" : keyword.trim();
        if (query.length() > 80) throw new GuiguException(400, "创作者关键词不能超过80字");
        String filter = query.isEmpty() ? "" : " AND u.nickname LIKE ? ESCAPE '!'";
        List<Object> params = new ArrayList<>();
        if (!query.isEmpty()) params.add("%" + query.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%");
        Long total = jdbc.queryForObject("SELECT COUNT(DISTINCT u.id)" + scope() + filter, Long.class, params.toArray());
        params.add(size);
        params.add((page - 1) * size);
        var records = jdbc.query(columns() + scope() + filter + " GROUP BY u.id ORDER BY play_count DESC,album_count DESC,u.id ASC LIMIT ? OFFSET ?",
                (row, index) -> new PublicCreatorVo(row.getLong("id"), row.getString("nickname"), row.getString("avatar_url"), row.getString("intro"),
                        row.getLong("album_count"), row.getLong("track_count"), row.getLong("play_count")), params.toArray());
        return new CreatorPageVo(records, total, page, size, (total + size - 1) / size);
    }

    public PublicCreatorVo profile(long id) {
        if (id <= 0) throw new GuiguException(400, "创作者编号无效");
        var rows = jdbc.query(columns() + scope() + " AND u.id=? GROUP BY u.id",
                (row, index) -> new PublicCreatorVo(row.getLong("id"), row.getString("nickname"), row.getString("avatar_url"), row.getString("intro"),
                        row.getLong("album_count"), row.getLong("track_count"), row.getLong("play_count")), id);
        if (rows.isEmpty()) throw new GuiguException(404, "创作者不存在或暂无公开作品");
        return rows.get(0);
    }

    public Map<String, Object> albums(long id, int page, int size) {
        validatePage(page, size);
        PublicCreatorVo creator = profile(id);
        var records = jdbc.queryForList("SELECT a.id,a.album_title AS albumTitle,a.cover_url AS coverUrl,a.album_intro AS albumIntro,"
                + "a.pay_type AS payType,a.price_type AS priceType,a.create_time AS createTime,"
                + "(SELECT COUNT(*) FROM " + catalog + "track_info t WHERE t.album_id=a.id AND " + TRACK_VISIBLE + ") AS includeTrackCount FROM "
                + catalog + "album_info a WHERE a.user_id=? AND " + VISIBLE + " ORDER BY a.create_time DESC,a.id DESC LIMIT ? OFFSET ?", id, size, (page - 1) * size);
        return Map.of("records", records, "total", creator.albumCount(), "current", page, "size", size, "pages", (creator.albumCount() + size - 1) / size);
    }

    public List<Map<String, Object>> popularTracks(long id) {
        profile(id);
        return jdbc.queryForList("SELECT t.id AS trackId,t.track_title AS trackTitle,t.media_duration AS mediaDuration,"
                + "COALESCE(NULLIF(t.cover_url,''),a.cover_url) AS coverUrl,a.id AS albumId,a.album_title AS albumTitle,a.pay_type AS payType,"
                + "a.price_type AS priceType,COALESCE(MAX(s.stat_num),0) AS playCount FROM " + catalog + "track_info t JOIN " + catalog
                + "album_info a ON a.id=t.album_id LEFT JOIN " + catalog + "track_stat s ON s.track_id=t.id AND s.stat_type='0701' AND s.is_deleted=0"
                + " WHERE a.user_id=? AND " + VISIBLE + " AND " + TRACK_VISIBLE
                + " GROUP BY t.id,a.id ORDER BY playCount DESC,t.id DESC LIMIT 10", id);
    }

    private void validatePage(int page, int size) {
        if (page < 1 || size < 1 || size > 50 || (long) page * size > 10000) throw new GuiguException(400, "创作者分页参数无效");
    }
}
