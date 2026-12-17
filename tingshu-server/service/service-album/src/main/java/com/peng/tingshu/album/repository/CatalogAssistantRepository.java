package com.peng.tingshu.album.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Repository
public class CatalogAssistantRepository {
    private final JdbcTemplate jdbc;
    private static final String VISIBLE = "a.is_open='1' AND a.status='0301' AND a.is_deleted=0";

    public CatalogAssistantRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public List<Map<String, Object>> find(String keyword, Long albumId, String mode) {
        if (albumId == null && keyword != null && !keyword.isBlank()) {
            var exact = select(" AND a.album_title=?", List.of(keyword.trim()), mode);
            if (!exact.isEmpty()) return exact;
        }
        List<Object> args = new ArrayList<>();
        String filter = "";
        if (albumId != null) { filter = " AND a.id=?"; args.add(albumId); }
        else if (keyword != null && !keyword.isBlank()) {
            String term = "%" + keyword.replace("=", "==").replace("%", "=%").replace("_", "=_") + "%";
            filter = " AND (a.album_title LIKE ? ESCAPE '=' OR a.album_intro LIKE ? ESCAPE '=' OR EXISTS (SELECT 1 FROM album_attribute_value av JOIN base_attribute_value v ON v.id=av.value_id WHERE av.album_id=a.id AND av.is_deleted=0 AND v.is_deleted=0 AND v.value_name LIKE ? ESCAPE '='))";
            args.addAll(List.of(term, term, term));
        }
        return select(filter, args, mode);
    }

    private List<Map<String, Object>> select(String filter, List<?> args, String mode) {
        return jdbc.queryForList("SELECT a.id,a.album_title,a.album_intro,a.include_track_count,a.is_finished,a.category3_id,COALESCE(s.plays,0) AS plays FROM album_info a LEFT JOIN (SELECT album_id,MAX(stat_num) AS plays FROM album_stat WHERE stat_type='0401' AND is_deleted=0 GROUP BY album_id) s ON s.album_id=a.id WHERE "
                + VISIBLE + filter + ("ranking".equals(mode) ? " ORDER BY plays DESC,a.id DESC" : " ORDER BY a.create_time DESC,a.id DESC") + " LIMIT 5", args.toArray());
    }

    public List<String> tags(long albumId) {
        return jdbc.queryForList("SELECT CONCAT(b.attribute_name,':',v.value_name) FROM album_attribute_value av JOIN base_attribute b ON b.id=av.attribute_id JOIN base_attribute_value v ON v.id=av.value_id WHERE av.album_id=? AND av.is_deleted=0 AND b.is_deleted=0 AND v.is_deleted=0 ORDER BY av.id LIMIT 20", String.class, albumId);
    }

    public List<String> category(long categoryId) {
        return jdbc.queryForList("SELECT CONCAT(category1_name,'/',category2_name,'/',category3_name) FROM base_category_view WHERE category3_id=? LIMIT 1", String.class, categoryId);
    }

    public Long albumForTrack(long trackId) {
        var rows = jdbc.queryForList("SELECT t.album_id FROM track_info t JOIN album_info a ON a.id=t.album_id WHERE t.id=? AND t.is_open='1' AND a.is_open='1' AND t.status='0501' AND a.status='0301' AND t.is_deleted=0 AND a.is_deleted=0", Long.class, trackId);
        return rows.isEmpty() ? null : rows.get(0);
    }


    public java.util.Map<String, Object> publicTrack(long trackId) {
        var rows = jdbc.queryForList("SELECT t.id,t.track_title,a.id AS album_id,a.album_title FROM track_info t JOIN album_info a ON a.id=t.album_id WHERE t.id=? AND t.is_open='1' AND a.is_open='1' AND t.status='0501' AND a.status='0301' AND t.is_deleted=0 AND a.is_deleted=0", trackId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public List<java.util.Map<String, Object>> publicAlbumTracks(long albumId, Long excludeTrackId, int limit) {
        return jdbc.queryForList("SELECT t.id,t.track_title,a.album_title FROM track_info t JOIN album_info a ON a.id=t.album_id WHERE a.id=? AND t.id<>? AND t.is_open='1' AND a.is_open='1' AND t.status='0501' AND a.status='0301' AND t.is_deleted=0 AND a.is_deleted=0 ORDER BY t.order_num ASC,t.id ASC LIMIT " + limit, albumId, excludeTrackId == null ? 0L : excludeTrackId);
    }

    public List<Long> publicTrackIds(List<Long> ids) {
        return jdbc.queryForList("SELECT t.id FROM track_info t JOIN album_info a ON a.id=t.album_id WHERE t.id IN ("
                + String.join(",", java.util.Collections.nCopies(ids.size(), "?"))
                + ") AND t.is_open='1' AND a.is_open='1' AND t.status='0501' AND a.status='0301' AND t.is_deleted=0 AND a.is_deleted=0", Long.class, ids.toArray());
    }

    public List<com.peng.tingshu.vo.album.CatalogCategory> categories() {
        return jdbc.query("SELECT id,name FROM base_category1 WHERE is_deleted=0 ORDER BY id",
                (row, index) -> new com.peng.tingshu.vo.album.CatalogCategory(row.getLong("id"), row.getString("name")));
    }
}
