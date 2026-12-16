package com.peng.tingshu.album.service;

import com.peng.tingshu.album.repository.CatalogAssistantRepository;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.vo.album.KnowledgeSourcePage;
import com.peng.tingshu.vo.album.KnowledgeSourceSnapshot;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class TrackKnowledgeSourceService {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSSSSS");
    private static final int MAX_IDS = 100;
    private static final String VISIBLE = "t.is_deleted=0 AND a.is_deleted=0 AND t.is_open='1' AND a.is_open='1' AND t.status='0501' AND a.status='0301'";
    private static final String CREDIT = "CASE WHEN LOCATE(' — ',t.track_title)>0 THEN TRIM(SUBSTRING_INDEX(t.track_title,' — ',-1)) END";

    private final JdbcTemplate jdbc;
    private final CatalogAssistantRepository catalog;

    public TrackKnowledgeSourceService(JdbcTemplate jdbc, CatalogAssistantRepository catalog) {
        this.jdbc = jdbc;
        this.catalog = catalog;
    }

    public KnowledgeSourcePage changes(String afterTime, long afterId, String upperTime, int limit) {
        validateTime(afterTime);
        String upper = upperTime == null || upperTime.isBlank() ? clock() : upperTime;
        validateTime(upper);
        if (afterId < 0 || limit < 1 || limit > MAX_IDS) throw new GuiguException(400, "声音知识扫描范围无效");
        List<Long> ids = jdbc.queryForList("SELECT t.id FROM track_info t JOIN album_info a ON a.id=t.album_id"
                + " WHERE (t.update_time>? OR (t.update_time=? AND t.id>?)) AND t.update_time<=? ORDER BY t.update_time,t.id LIMIT ?",
                Long.class, afterTime, afterTime, afterId, upper, limit);
        if (ids.isEmpty()) return new KnowledgeSourcePage(upper, List.of());
        return new KnowledgeSourcePage(upper, snapshots(ids));
    }

    public List<KnowledgeSourceSnapshot> snapshots(List<Long> ids) {
        if (ids == null || ids.isEmpty() || ids.size() > MAX_IDS || ids.stream().anyMatch(id -> id == null || id <= 0)) {
            throw new GuiguException(400, "声音知识来源编号无效");
        }
        List<Long> distinct = ids.stream().distinct().toList();
        List<Object> args = new ArrayList<>(distinct);
        List<Map<String, Object>> rows = jdbc.queryForList(trackQuery("t.id IN ("
                + String.join(",", Collections.nCopies(distinct.size(), "?")) + ")"), args.toArray());
        Map<Long, Map<String, Object>> rowsById = new java.util.HashMap<>();
        for (var row : rows) rowsById.put(((Number) row.get("id")).longValue(), row);
        Set<Long> missing = new HashSet<>(distinct);
        missing.removeAll(rowsById.keySet());
        String now = clock();
        List<KnowledgeSourceSnapshot> result = new ArrayList<>(ids.size());
        Map<Long, List<String>> categoriesById = new HashMap<>();
        Map<Long, List<String>> tagsByAlbum = new HashMap<>();
        for (Long id : ids) {
            if (rowsById.containsKey(id)) result.add(snapshot(rowsById.get(id), categoriesById, tagsByAlbum));
            else result.add(new KnowledgeSourceSnapshot(id, "已移除声音", "", now, false));
        }
        if (!missing.isEmpty()) {
            jdbc.update("UPDATE track_info SET update_time=COALESCE(update_time,CURRENT_TIMESTAMP(6)) WHERE id IN ("
                    + String.join(",", Collections.nCopies(missing.size(), "?")) + ")", missing.toArray());
        }
        return result;
    }

    private String trackQuery(String condition) {
        return "SELECT t.id,t.track_title,t.update_time,DATE_FORMAT(t.update_time,'%Y-%m-%d %H:%i:%s.%f') AS changed,a.id AS album_id,"
                + "a.album_title,a.category3_id," + CREDIT + " AS performer,(t.is_deleted=0 AND a.is_deleted=0 AND t.is_open='1' AND a.is_open='1' AND t.status='0501' AND a.status='0301') AS eligible"
                + " FROM track_info t JOIN album_info a ON a.id=t.album_id WHERE " + condition;
    }

    private KnowledgeSourceSnapshot snapshot(Map<String, Object> row, Map<Long, List<String>> categoriesById,
                                             Map<Long, List<String>> tagsByAlbum) {
        long id = ((Number) row.get("id")).longValue();
        Object eligibility = row.get("eligible");
        boolean eligible = Boolean.TRUE.equals(eligibility)
                || eligibility instanceof Number number && number.intValue() != 0;
        String title = eligible ? (String) row.get("track_title") : "已移除声音";
        if (title.length() > 200) title = title.substring(0, 200);
        if (!eligible) return new KnowledgeSourceSnapshot(id, title, "", String.valueOf(row.get("changed")), false);
        StringBuilder content = new StringBuilder("声音ID=").append(id)
                .append("；专辑ID=").append(((Number) row.get("album_id")).longValue())
                .append("；演唱=").append(row.get("performer") == null ? "未知" : row.get("performer")).append('\n');
        List<String> categories = categoriesById.computeIfAbsent(((Number) row.get("category3_id")).longValue(), catalog::category);
        if (!categories.isEmpty()) content.append("分类=").append(categories.get(0)).append('\n');
        for (String tag : tagsByAlbum.computeIfAbsent(((Number) row.get("album_id")).longValue(), catalog::tags)) content.append("标签=").append(tag).append('\n');
        content.append("更新时间=").append(row.get("changed"));
        return new KnowledgeSourceSnapshot(id, title, content.toString(), String.valueOf(row.get("changed")), true);
    }

    private String clock() {
        return jdbc.queryForObject("SELECT DATE_FORMAT(TIMESTAMPADD(SECOND,-5,CURRENT_TIMESTAMP(6)),'%Y-%m-%d %H:%i:%s.%f')", String.class);
    }

    private void validateTime(String value) {
        try {
            LocalDateTime.parse(value, TIME);
        } catch (RuntimeException failure) {
            throw new GuiguException(400, "声音知识游标时间格式无效");
        }
    }
}
