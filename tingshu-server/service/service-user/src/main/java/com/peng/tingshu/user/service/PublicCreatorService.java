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
    private final boolean excludeLabeledDemo;
    private static final String ACTIVE = "u.is_deleted=0 AND u.status='1'";
    private static final String VISIBLE = "a.is_deleted=0 AND a.is_open='1' AND a.status='0301'";
    private static final String TRACK_VISIBLE = "t.is_deleted=0 AND t.is_open='1' AND t.status='0501'";

    public PublicCreatorService(JdbcTemplate jdbc, @Value("${creator.catalog-schema:tingshu_album}") String schema,
                                @Value("${recommendations.exclude-labeled-demo:true}") boolean excludeLabeledDemo) {
        if (!schema.matches("[a-zA-Z0-9_]{1,64}")) throw new IllegalArgumentException("Invalid creator catalog schema");
        this.jdbc = jdbc;
        this.catalog = "`" + schema + "`.";
        this.excludeLabeledDemo = excludeLabeledDemo;
    }

    private String scope() {
        return " FROM user_info u JOIN " + catalog + "album_info a ON a.user_id=u.id AND " + VISIBLE
                + demoAlbumFilter()
                + " WHERE " + ACTIVE;
    }

    private String demoAlbumFilter() {
        return excludeLabeledDemo ? " AND a.album_title NOT LIKE '演示·%'" : "";
    }

    private String columns() {
        return "SELECT u.id,u.nickname,u.avatar_url,u.intro,u.hero_bg_url,u.hero_bg_type,COUNT(a.id) AS album_count,"
                + "COALESCE(SUM((SELECT MAX(s.stat_num) FROM " + catalog + "album_stat s WHERE s.album_id=a.id AND s.stat_type='0401' AND s.is_deleted=0)),0) AS play_count,"
                + "COALESCE(SUM((SELECT COUNT(*) FROM " + catalog + "track_info t WHERE t.album_id=a.id AND " + TRACK_VISIBLE + ")),0) AS track_count";
    }

    @org.springframework.transaction.annotation.Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    public CreatorPageVo search(String keyword, int page, int size) {
        return search(keyword, page, size, false);
    }

    @org.springframework.transaction.annotation.Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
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
        List<Object> filterParams = new ArrayList<>();
        if (!query.isEmpty()) filterParams.add(exact ? query : "%" + query.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%");
        int offset = (page - 1) * size;
        List<Object> pageParams = new ArrayList<>(filterParams);
        pageParams.add(size);
        pageParams.add(offset);
        CreatorSlice slice = queryTimed(creatorPageSql(filter), pageParams, rs -> {
            List<PublicCreatorVo> records = new ArrayList<>();
            long foundTotal = 0;
            while (rs.next()) {
                foundTotal = rs.getLong("total_creators");
                records.add(new PublicCreatorVo(rs.getLong("id"), rs.getString("nickname"), rs.getString("avatar_url"), rs.getString("intro"),
                        rs.getLong("album_count"), rs.getLong("track_count"), rs.getLong("play_count"), rs.getString("hero_bg_url"), rs.getString("hero_bg_type")));
            }
            return new CreatorSlice(records, foundTotal);
        });
        long total = slice.total();
        if (slice.records().isEmpty() && offset > 0) {
            Long counted = queryTimed("SELECT COUNT(DISTINCT u.id)" + scope() + filter, filterParams, rs -> rs.next() ? rs.getLong(1) : 0L);
            total = counted == null ? 0 : counted;
        }
        var records = slice.records();
        return new CreatorPageVo(records, total, page, size, (total + size - 1) / size);
    }

    private String creatorPageSql(String filter) {
        return "SELECT id,nickname,avatar_url,intro,hero_bg_url,hero_bg_type,album_count,play_count,track_count,COUNT(*) OVER() AS total_creators FROM ("
                + "SELECT u.id,u.nickname,u.avatar_url,u.intro,u.hero_bg_url,u.hero_bg_type,COUNT(a.id) AS album_count,"
                + "COALESCE(SUM(s.play_count),0) AS play_count,COALESCE(SUM(tc.track_count),0) AS track_count"
                + " FROM user_info u JOIN " + catalog + "album_info a ON a.user_id=u.id AND " + VISIBLE + demoAlbumFilter()
                + " LEFT JOIN (SELECT album_id,MAX(stat_num) AS play_count FROM " + catalog
                + "album_stat WHERE stat_type='0401' AND is_deleted=0 GROUP BY album_id) s ON s.album_id=a.id"
                + " LEFT JOIN (SELECT album_id,COUNT(*) AS track_count FROM " + catalog
                + "track_info WHERE is_deleted=0 AND is_open='1' AND status='0501' GROUP BY album_id) tc ON tc.album_id=a.id"
                + " WHERE " + ACTIVE + filter + " GROUP BY u.id) creators"
                + " ORDER BY play_count DESC,album_count DESC,id ASC LIMIT ? OFFSET ?";
    }

    private <T> T queryTimed(String sql, List<Object> params, org.springframework.jdbc.core.ResultSetExtractor<T> extractor) {
        return jdbc.query(sql, statement -> {
            statement.setQueryTimeout(5);
            for (int index = 0; index < params.size(); index++) statement.setObject(index + 1, params.get(index));
        }, extractor);
    }

    private record CreatorSlice(List<PublicCreatorVo> records, long total) {}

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
                    + catalog + "album_info a WHERE a.user_id=? AND " + VISIBLE + demoAlbumFilter()
                    + " ORDER BY a.create_time DESC,a.id DESC LIMIT ? OFFSET ?", id, size, (page - 1) * size);
        return Map.of("records", records, "total", albumCount, "current", page, "size", size, "pages", (albumCount + size - 1) / size);
    }

    public List<Map<String, Object>> popularTracks(long id) {
        publicAlbumCount(id);
        return jdbc.queryForList("SELECT t.id AS trackId,t.track_title AS trackTitle,t.media_duration AS mediaDuration,"
                + "COALESCE(NULLIF(t.cover_url,''),a.cover_url) AS coverUrl,a.id AS albumId,a.album_title AS albumTitle,a.pay_type AS payType,"
                + "a.price_type AS priceType,COALESCE(MAX(s.stat_num),0) AS playCount FROM " + catalog + "track_info t JOIN " + catalog
                + "album_info a ON a.id=t.album_id LEFT JOIN " + catalog + "track_stat s ON s.track_id=t.id AND s.stat_type='0701' AND s.is_deleted=0"
                + " WHERE a.user_id=? AND " + VISIBLE + demoAlbumFilter() + " AND " + TRACK_VISIBLE
                + " GROUP BY t.id,a.id ORDER BY playCount DESC,t.id DESC LIMIT 10", id);
    }

    @org.springframework.transaction.annotation.Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    public Map<String, Object> searchTracks(String keyword, int page, int size) {
        validatePage(page, size);
        String title = keyword.strip();
        if (title.isEmpty() || title.length() > 80) throw new GuiguException(400, "声音关键词需为1～80字");
        String escaped = title.replace("!", "!!").replace("%", "!%").replace("_", "!_");
        var mapper = new org.springframework.jdbc.core.ColumnMapRowMapper();
        var rows = queryTimed("SELECT t.id AS trackId,t.track_title AS trackTitle,t.media_duration AS mediaDuration,"
                + "COALESCE(NULLIF(t.cover_url,''),a.cover_url) AS coverUrl,a.id AS albumId,a.album_title AS albumTitle,"
                + "u.nickname AS creator,a.pay_type AS payType,a.price_type AS priceType,"
                + "CASE WHEN t.order_num>0 AND t.order_num<=a.tracks_for_free THEN 1 ELSE 0 END AS freePreview"
                + " FROM " + catalog + "track_info t STRAIGHT_JOIN " + catalog + "album_info a ON a.id=t.album_id"
                + " LEFT JOIN user_info u ON u.id=a.user_id AND " + ACTIVE
                + " WHERE " + TRACK_VISIBLE + " AND " + VISIBLE + demoAlbumFilter() + " AND t.track_title LIKE ? ESCAPE '!'"
                // 先按曲名相关性排完整结果，再分页。兼容旧标题里的“曲名 — 署名”。
                + " ORDER BY (t.track_title=?) DESC,"
                + " (COALESCE(t.track_name,'')=? OR TRIM(SUBSTRING_INDEX(t.track_title,' — ',1))=?) DESC,"
                + " (LOCATE(?,SUBSTRING_INDEX(t.track_title,' — ',1))>0) DESC,"
                + " LOCATE(?,t.track_title),CHAR_LENGTH(SUBSTRING_INDEX(t.track_title,' — ',1)),t.track_title,t.id LIMIT ? OFFSET ?",
                List.of("%" + escaped + "%", title, title, title, title, title, size + 1, (page - 1) * size), rs -> {
                    List<Map<String, Object>> list = new ArrayList<>();
                    int index = 0;
                    while (rs.next()) list.add(mapper.mapRow(rs, index++));
                    return list;
                });
        return Map.of("records", rows.subList(0, Math.min(size, rows.size())), "hasMore", rows.size() > size);
    }

    private void validatePage(int page, int size) {
        if (page < 1 || size < 1 || size > 50 || (long) page * size > 10000) throw new GuiguException(400, "创作者分页参数无效");
    }

    private long publicAlbumCount(long id) {
        if (id <= 0) throw new GuiguException(400, "创作者编号无效");
        Long count = jdbc.queryForObject("SELECT COUNT(a.id)" + scope() + " AND u.id=?", Long.class, id);
        if (count == null || count == 0) throw new GuiguException(404, "创作者不存在或暂无公开作品");
        return count;
    }
}
