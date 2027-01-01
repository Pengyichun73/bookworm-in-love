package com.peng.tingshu.user.service;

import com.peng.tingshu.common.util.MongoUtil;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.model.user.UserListenProcess;
import com.peng.tingshu.vo.user.ListeningPreference;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

@Service
public class PersonalProfileService {
    public record Listen(long trackId, long albumId, String title, String albumTitle,
                         String coverUrl, BigDecimal position, BigDecimal duration, Date updatedAt, boolean available) { }
    public record ListenPage(List<Listen> records, long total, int current, int size, long pages) { }
    public record Overview(Map<String, Long> counts, List<Listen> recentListens,
                           List<Map<String, Object>> publishedAlbums, List<String> unavailableSections) { }

    private final JdbcTemplate jdbc;
    private final MongoTemplate mongo;
    private final String catalog;
    @Value("${recommendations.exclude-labeled-demo:true}")
    private boolean excludeLabeledDemo;

    public PersonalProfileService(JdbcTemplate jdbc, MongoTemplate mongo,
                                  @Value("${creator.catalog-schema:tingshu_album}") String schema) {
        if (!schema.matches("[a-zA-Z0-9_]{1,64}")) throw new IllegalArgumentException("Invalid catalog schema");
        this.jdbc = jdbc;
        this.mongo = mongo;
        this.catalog = "`" + schema + "`.";
    }

    public Overview overview(Long userId) {
        Map<String, Long> counts = new LinkedHashMap<>();
        List<String> unavailable = new ArrayList<>();
        counts.put("subscriptions", read("subscriptions", unavailable, () -> count(MongoUtil.MongoCollectionEnum.USER_SUBSCRIBE, userId), null));
        counts.put("collections", read("collections", unavailable, () -> count(MongoUtil.MongoCollectionEnum.USER_COLLECT, userId), null));
        counts.put("listeningRecords", read("history", unavailable, () -> mongo.count(historyQuery(userId),
                MongoUtil.getCollectionName(MongoUtil.MongoCollectionEnum.USER_LISTEN_PROCESS, userId)), null));
        counts.put("purchases", read("purchases", unavailable, () -> jdbc.queryForObject(
                "SELECT (SELECT COUNT(*) FROM user_paid_album WHERE user_id=? AND is_deleted=0)"
                        + "+(SELECT COUNT(*) FROM user_paid_track WHERE user_id=? AND is_deleted=0)", Long.class, userId, userId), null));
        counts.put("createdAlbums", read("creations", unavailable, () -> jdbc.queryForObject(
                "SELECT COUNT(*) FROM " + catalog + "album_info WHERE user_id=? AND is_deleted=0", Long.class, userId), null));
        List<Listen> recent = read("recentListens", unavailable, () -> recentListens(userId), List.of());
        List<Map<String, Object>> albums = read("publishedAlbums", unavailable, () -> jdbc.queryForList(
                "SELECT id,album_title AS albumTitle,cover_url AS coverUrl,include_track_count AS includeTrackCount,"
                        + "pay_type AS payType,price_type AS priceType FROM " + catalog
                        + "album_info WHERE user_id=? AND is_deleted=0 AND is_open='1' AND status='0301'"
                        + (excludeLabeledDemo ? " AND album_title NOT LIKE '演示·%'" : "")
                        + " ORDER BY create_time DESC,id DESC LIMIT 6", userId), List.of());
        return new Overview(counts, recent, albums, unavailable);
    }

    private long count(MongoUtil.MongoCollectionEnum collection, Long userId) {
        return mongo.count(Query.query(Criteria.where("userId").is(userId)), MongoUtil.getCollectionName(collection, userId));
    }

    private Query historyQuery(Long userId) {
        return Query.query(Criteria.where("userId").is(userId).and("isShow").is(1).and("trackId").gt(0));
    }

    private List<Listen> recentListens(Long userId) {
        return recentListens(userId, 0, 12);
    }


    public ListeningPreference preference(Long userId) {
        if (userId == null || userId <= 0) throw new GuiguException(400, "用户无效");
        Date cutoff = new Date(System.currentTimeMillis() - 90L * 24 * 60 * 60 * 1000);
        List<UserListenProcess> records = mongo.find(historyQuery(userId).addCriteria(Criteria.where("updateTime").gte(cutoff))
                .with(Sort.by(Sort.Direction.DESC, "updateTime")).limit(200), UserListenProcess.class,
                MongoUtil.getCollectionName(MongoUtil.MongoCollectionEnum.USER_LISTEN_PROCESS, userId));
        if (records.isEmpty()) return new ListeningPreference(90, 0, 0, List.of(), List.of());
        List<Long> ids = records.stream().map(UserListenProcess::getTrackId).filter(id -> id != null && id > 0).distinct().toList();
        Map<Long, Map<String, Object>> tracks = publicTracks(ids);
        Map<Long, int[]> counts = new LinkedHashMap<>();
        Map<Long, String> albumTitles = new LinkedHashMap<>();
        List<ListeningPreference.Item> recent = new ArrayList<>();
        int visible = 0;
        for (var record : records) {
            var row = tracks.get(record.getTrackId());
            if (row == null) continue;
            visible++;
            long albumId = ((Number) row.get("album_id")).longValue();
            counts.computeIfAbsent(albumId, key -> new int[1])[0]++;
            albumTitles.putIfAbsent(albumId, plain(row.get("album_title")));
            if (recent.stream().noneMatch(item -> item.id() == record.getTrackId()) && recent.size() < 8) {
                recent.add(new ListeningPreference.Item(record.getTrackId(), albumId, plain(row.get("track_title")),
                        plain(row.get("album_title")), 1, "/track/" + record.getTrackId()));
            }
        }
        List<ListeningPreference.Item> albums = counts.entrySet().stream().filter(entry -> entry.getValue()[0] >= 2)
                .sorted((left, right) -> right.getValue()[0] == left.getValue()[0]
                        ? Long.compare(left.getKey(), right.getKey()) : Integer.compare(right.getValue()[0], left.getValue()[0]))
                .limit(5).map(entry -> new ListeningPreference.Item(entry.getKey(), entry.getKey(), albumTitles.get(entry.getKey()),
                        albumTitles.get(entry.getKey()), entry.getValue()[0], "/album/" + entry.getKey())).toList();
        return new ListeningPreference(90, records.size(), visible, albums, recent);
    }

    public ListenPage listens(Long userId, int page, int size) {
        if (page < 1 || size < 1 || size > 50 || (long) page * size > 10000) throw new GuiguException(400, "收听记录分页参数无效");
        long total = mongo.count(historyQuery(userId), MongoUtil.getCollectionName(MongoUtil.MongoCollectionEnum.USER_LISTEN_PROCESS, userId));
        return new ListenPage(recentListens(userId, (long) (page - 1) * size, size), total, page, size, (total + size - 1) / size);
    }

    private List<Listen> recentListens(Long userId, long skip, int size) {
        List<UserListenProcess> records = mongo.find(historyQuery(userId).with(Sort.by(Sort.Direction.DESC, "updateTime")).skip(skip).limit(size),
                UserListenProcess.class, MongoUtil.getCollectionName(MongoUtil.MongoCollectionEnum.USER_LISTEN_PROCESS, userId));
        if (records.isEmpty()) return List.of();
        List<Long> ids = records.stream().map(UserListenProcess::getTrackId).distinct().toList();
        String placeholders = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
        Map<Long, Map<String, Object>> tracks = new LinkedHashMap<>();
        for (var row : jdbc.queryForList("SELECT t.id,t.album_id,t.track_title,t.media_duration,a.album_title,"
                + "COALESCE(NULLIF(t.cover_url,''),a.cover_url) AS cover_url FROM " + catalog + "track_info t JOIN "
                + catalog + "album_info a ON a.id=t.album_id WHERE t.id IN (" + placeholders + ")"
                + " AND t.is_deleted=0 AND t.is_open='1' AND t.status='0501'"
                + " AND a.is_deleted=0 AND a.is_open='1' AND a.status='0301'", ids.toArray())) {
            tracks.put(((Number) row.get("id")).longValue(), row);
        }
        List<Listen> result = new ArrayList<>();
        for (var record : records) {
            var row = tracks.get(record.getTrackId());
            if (row == null) {
                result.add(new Listen(record.getTrackId(), record.getAlbumId(), "声音暂不可用", "", null,
                        record.getBreakSecond(), null, record.getUpdateTime(), false));
                continue;
            }
            result.add(new Listen(record.getTrackId(), ((Number) row.get("album_id")).longValue(),
                    (String) row.get("track_title"), (String) row.get("album_title"), (String) row.get("cover_url"),
                    record.getBreakSecond(), row.get("media_duration") == null ? null : new BigDecimal(row.get("media_duration").toString()), record.getUpdateTime(), true));
        }
        return result;
    }


    private Map<Long, Map<String, Object>> publicTracks(List<Long> ids) {
        Map<Long, Map<String, Object>> tracks = new LinkedHashMap<>();
        if (ids.isEmpty()) return tracks;
        String placeholders = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
        String sql = "SELECT t.id,t.album_id,t.track_title,a.album_title FROM " + catalog
                + "track_info t JOIN " + catalog + "album_info a ON a.id=t.album_id WHERE t.id IN (" + placeholders
                + ") AND t.is_deleted=0 AND t.is_open='1' AND t.status='0501'"
                + " AND a.is_deleted=0 AND a.is_open='1' AND a.status='0301'"
                + (excludeLabeledDemo ? " AND a.album_title NOT LIKE '演示·%' AND t.track_title NOT LIKE '演示片段 %'" : "");
        for (var row : jdbc.queryForList(sql, ids.toArray())) {
            tracks.put(((Number) row.get("id")).longValue(), row);
        }
        return tracks;
    }

    private String plain(Object value) {
        String text = value == null ? "" : value.toString().replaceAll("[\\p{Cc}]", " ").strip();
        return text.substring(0, Math.min(text.length(), 200));
    }

    private <Value> Value read(String section, List<String> unavailable, Supplier<Value> action, Value fallback) {
        try { return action.get(); }
        catch (org.springframework.dao.DataAccessException failure) { unavailable.add(section); return fallback; }
    }
}
