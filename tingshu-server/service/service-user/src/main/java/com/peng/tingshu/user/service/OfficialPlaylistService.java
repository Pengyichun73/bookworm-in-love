package com.peng.tingshu.user.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.util.MongoUtil;
import com.peng.tingshu.model.user.UserListenProcess;
import com.peng.tingshu.vo.user.OfficialPlaylist;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class OfficialPlaylistService {
    private static final ZoneId ZONE = ZoneId.of("Asia/Hong_Kong");
    private static final Duration DAILY_TTL = Duration.ofDays(8);
    private static final Duration RADAR_TTL = Duration.ofDays(21);
    private final JdbcTemplate jdbc;
    private final MongoTemplate mongo;
    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final String catalog;
    private final boolean excludeLabeledDemo;

    public OfficialPlaylistService(JdbcTemplate jdbc, MongoTemplate mongo, StringRedisTemplate redis, ObjectMapper json,
                                   @Value("${creator.catalog-schema:tingshu_album}") String schema,
                                   @Value("${recommendations.exclude-labeled-demo:true}") boolean excludeLabeledDemo) {
        if (!schema.matches("[a-zA-Z0-9_]{1,64}")) throw new IllegalArgumentException("Invalid catalog schema");
        this.jdbc = jdbc;
        this.mongo = mongo;
        this.redis = redis;
        this.json = json;
        this.catalog = "`" + schema + "`.";
        this.excludeLabeledDemo = excludeLabeledDemo;
    }

    public List<OfficialPlaylist.StyleOption> styles() {
        String sql = "SELECT c3.id AS category3_id,c3.name AS category_name,c1.name AS category1_name,COUNT(*) AS public_count"
                + " FROM " + catalog + "track_info t"
                + " JOIN " + catalog + "album_info a ON a.id=t.album_id"
                + " JOIN " + catalog + "base_category3 c3 ON c3.id=a.category3_id AND c3.is_deleted=0"
                + " JOIN " + catalog + "base_category2 c2 ON c2.id=c3.category2_id AND c2.is_deleted=0"
                + " JOIN " + catalog + "base_category1 c1 ON c1.id=c2.category1_id AND c1.is_deleted=0"
                + publicWhere()
                + " GROUP BY c3.id,c3.name,c1.id,c1.name,c1.order_num,c3.order_num"
                + " ORDER BY c1.order_num,c1.id,c3.order_num,c3.id";
        return jdbc.query(sql, (row, index) -> new OfficialPlaylist.StyleOption(
                row.getLong("category3_id"), plain(row.getString("category_name")),
                plain(row.getString("category1_name")), row.getInt("public_count")));
    }

    public OfficialPlaylist playlist(Long userId, String kind, Long category3Id, boolean refresh) {
        if (userId == null || userId <= 0) throw new GuiguException(400, "用户无效");
        Kind selected = Kind.parse(kind);
        if (selected == Kind.STYLE && (category3Id == null || category3Id <= 0)) throw new GuiguException(400, "请选择已有三级分类");
        String period = period(selected, category3Id);
        String key = key(userId, selected, category3Id, period, refresh);
        OfficialPlaylist cached = read(key);
        if (cached != null) {
            boolean available = !refresh && !Boolean.TRUE.equals(redis.hasKey(refreshMark(userId, selected, category3Id, period)));
            return available == cached.refreshAvailable() ? cached : retouch(cached, available);
        }
        if (refresh && redis.hasKey(refreshMark(userId, selected, category3Id, period))) {
            throw new GuiguException(409, "本周期已经换过一批");
        }
        OfficialPlaylist original = refresh ? requiredOriginal(userId, selected, category3Id, period) : null;
        OfficialPlaylist created = generate(userId, selected, category3Id, period, refresh, original);
        write(key, created, selected == Kind.RADAR ? RADAR_TTL : DAILY_TTL);
        if (refresh) redis.opsForValue().set(refreshMark(userId, selected, category3Id, period), "1", selected == Kind.RADAR ? RADAR_TTL : DAILY_TTL);
        return created;
    }

    private OfficialPlaylist requiredOriginal(Long userId, Kind kind, Long category3Id, String period) {
        OfficialPlaylist original = read(key(userId, kind, category3Id, period, false));
        if (original != null) return original;
        return playlist(userId, kind.wire, category3Id, false);
    }

    private OfficialPlaylist generate(Long userId, Kind kind, Long category3Id, String period, boolean refresh, OfficialPlaylist original) {
        List<ListenFact> listens = listens(userId);
        int visible = listens.size();
        boolean personal = visible >= 5;
        Map<Long, CategoryRef> categories = categories();
        if (kind == Kind.STYLE && !categories.containsKey(category3Id)) throw new GuiguException(404, "所选分类不存在或已删除");
        Set<Long> excluded = new HashSet<>();
        if (original != null) original.tracks().forEach(track -> excluded.add(track.trackId()));
        Set<Long> yesterday = kind == Kind.DAILY ? snapshotIds(userId, Kind.DAILY, null, date().minusDays(1).toString(), false) : Set.of();
        Set<Long> todayDaily = kind == Kind.RADAR ? dailyIds(userId) : Set.of();
        List<Candidate> candidates = candidates(kind, category3Id, listens, categories);
        Map<Long, Double> popularity = popularity(candidates);
        List<Scored> ranked = new ArrayList<>();
        for (Candidate candidate : candidates) {
            if (excluded.contains(candidate.trackId)) continue;
            if (kind == Kind.RADAR && todayDaily.contains(candidate.trackId)) continue;
            ranked.add(score(candidate, kind, listens, categories, popularity, yesterday, personal));
        }
        ranked.sort(Comparator.comparingDouble(Scored::score).reversed().thenComparingLong(item -> item.candidate.trackId));
        List<Scored> selected = diversify(ranked, kind);
        String categoryName = kind == Kind.STYLE ? categories.get(category3Id).name : null;
        List<OfficialPlaylist.Track> tracks = new ArrayList<>();
        for (int index = 0; index < selected.size(); index++) {
            Scored item = selected.get(index);
            tracks.add(new OfficialPlaylist.Track(index + 1, item.candidate.trackId, item.candidate.albumId,
                    item.candidate.title, item.candidate.albumTitle, item.candidate.coverUrl, item.candidate.categoryName,
                    item.reason, "/track/" + item.candidate.trackId));
        }
        boolean styleHistory = categoryCount(listens, category3Id) > 0;
        String scoring = !personal || (kind == Kind.STYLE && !styleHistory) ? "public-heat" : "personal";
        String resolved = tracks.size() < 8 ? "insufficient" : scoring;
        String note = explanation(kind, personal, styleHistory);
        if (tracks.size() < 8) note = note + "符合条件的公开免费声音不足8首，未用其他分类或付费内容补齐。";
        return new OfficialPlaylist(kind.wire, title(kind, categoryName), resolved, note,
                kind == Kind.STYLE ? category3Id : null, categoryName, period, Instant.now().toString(), refresh,
                !refresh, visible, tracks);
    }

    private Set<Long> dailyIds(Long userId) {
        String period = date().toString();
        OfficialPlaylist existing = read(key(userId, Kind.DAILY, null, period, false));
        if (existing == null) existing = playlist(userId, Kind.DAILY.wire, null, false);
        Set<Long> ids = new HashSet<>();
        existing.tracks().forEach(track -> ids.add(track.trackId()));
        return ids;
    }

    private Set<Long> snapshotIds(Long userId, Kind kind, Long category3Id, String period, boolean refresh) {
        OfficialPlaylist snapshot = read(key(userId, kind, category3Id, period, refresh));
        if (snapshot == null) return Set.of();
        Set<Long> ids = new HashSet<>();
        snapshot.tracks().forEach(track -> ids.add(track.trackId()));
        OfficialPlaylist refreshed = read(key(userId, kind, category3Id, period, true));
        if (refreshed != null) refreshed.tracks().forEach(track -> ids.add(track.trackId()));
        return ids;
    }

    private List<Scored> diversify(List<Scored> ranked, Kind kind) {
        int limit = kind == Kind.STYLE ? 15 : 20;
        int perAlbum = kind == Kind.RADAR ? Math.max(1, limit / 5) : 2;
        Map<Long, Integer> used = new HashMap<>();
        List<Scored> picked = new ArrayList<>();
        for (Scored item : ranked) {
            if (picked.size() == limit) break;
            int count = used.getOrDefault(item.candidate.albumId, 0);
            if (count >= perAlbum) continue;
            picked.add(item);
            used.put(item.candidate.albumId, count + 1);
        }
        return picked;
    }

    private Scored score(Candidate candidate, Kind kind, List<ListenFact> listens, Map<Long, CategoryRef> categories,
                         Map<Long, Double> popularity, Set<Long> yesterday, boolean personal) {
        Map<Long, Integer> albumCounts = albumCounts(listens);
        int categoryTotal = categoryCount(listens, candidate.category3Id);
        double affinity = listens.isEmpty() ? 0 : Math.min(1, categoryTotal / (double) listens.size());
        int repeats = albumCounts.getOrDefault(candidate.albumId, 0);
        double albumAffinity = repeats >= 2 ? Math.min(repeats, 8) / 8d : 0;
        double fresh = freshness(candidate.createdAt);
        boolean heard14 = heardWithin(listens, candidate.trackId, 14);
        boolean heard30 = heardWithin(listens, candidate.trackId, 30);
        double popular = popularity.getOrDefault(candidate.trackId, 0d);
        boolean heardTrack = listens.stream().anyMatch(item -> item.trackId == candidate.trackId);
        double sameAlbumUnheard = repeats > 0 && !heardTrack ? 1 : 0;
        double adjacent = adjacent(candidate, listens, categories);
        double raw;
        String reason;
        if (kind == Kind.RADAR) {
            raw = 0.35 * adjacent + 0.25 * popular + 0.20 * sameAlbumUnheard - (heard30 ? 0.60 : 0);
            reason = adjacent >= 1 ? "相邻分类" : adjacent > 0 ? "相近分类" : sameAlbumUnheard > 0 ? "同专辑未听声音" : "公开热度";
        } else if (!personal || (kind == Kind.STYLE && categoryTotal == 0)) {
            raw = 0.80 * popular + 0.20 * fresh;
            reason = "该范围公开热度";
        } else {
            double categoryWeight = kind == Kind.STYLE ? 0 : 0.45 * affinity;
            raw = categoryWeight + 0.25 * albumAffinity + 0.20 * popular + 0.10 * fresh - (heard14 ? 0.50 : 0) - (yesterday.contains(candidate.trackId) ? 0.30 : 0);
            reason = albumAffinity > 0 ? "重复收听的专辑" : affinity > 0 ? "近期收听分类" : popular > 0 ? "公开热度" : "较新的公开声音";
        }
        return new Scored(candidate, Math.round(raw * 10000d) / 10000d, reason);
    }

    private double adjacent(Candidate candidate, List<ListenFact> listens, Map<Long, CategoryRef> categories) {
        boolean same = false;
        boolean sibling = false;
        boolean family = false;
        for (ListenFact listen : listens) {
            if (listen.category3Id == candidate.category3Id) same = true;
            else if (listen.category2Id == candidate.category2Id) sibling = true;
            else if (listen.category1Id == candidate.category1Id) family = true;
        }
        if (same || categories.get(candidate.category3Id) == null) return 0;
        if (sibling) return 1;
        return family ? 0.5 : 0;
    }

    private List<Candidate> candidates(Kind kind, Long category3Id, List<ListenFact> listens, Map<Long, CategoryRef> categories) {
        Set<Long> categoryIds = new HashSet<>();
        Set<Long> albumIds = new HashSet<>();
        listens.forEach(item -> { categoryIds.add(item.category3Id); albumIds.add(item.albumId); });
        if (kind == Kind.STYLE) return query(null, null, category3Id, 400);
        if (kind == Kind.RADAR) {
            Set<Long> explored = new HashSet<>();
            for (Long listened : categoryIds) {
                CategoryRef source = categories.get(listened);
                if (source == null) continue;
                categories.values().forEach(item -> {
                    if (item.id != listened && (item.category2Id == source.category2Id || item.category1Id == source.category1Id)) explored.add(item.id);
                });
            }
            List<Candidate> found = explored.isEmpty() ? query(null, null, null, 400) : query(explored, null, null, 400);
            found.addAll(query(null, albumIds, null, 200));
            return dedupe(found);
        }
        if (categoryIds.isEmpty()) return query(null, null, null, 400);
        List<Candidate> found = query(categoryIds, null, null, 400);
        found.addAll(query(null, albumIds, null, 200));
        return dedupe(found);
    }

    private List<Candidate> query(Set<Long> categoryIds, Set<Long> albumIds, Long category3Id, int limit) {
        if (categoryIds != null && categoryIds.isEmpty()) return List.of();
        if (albumIds != null && albumIds.isEmpty()) return List.of();
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder("SELECT t.id AS track_id,t.album_id,t.track_title,COALESCE(t.create_time,a.create_time) AS created_at,")
                .append("a.album_title,a.category3_id,COALESCE(NULLIF(t.cover_url,''),a.cover_url) AS cover_url,")
                .append("c3.name AS category_name,c3.category2_id,c2.category1_id,COALESCE(s.stat_num,0) AS plays FROM ")
                .append(catalog).append("track_info t JOIN ").append(catalog).append("album_info a ON a.id=t.album_id JOIN ")
                .append(catalog).append("base_category3 c3 ON c3.id=a.category3_id AND c3.is_deleted=0 JOIN ")
                .append(catalog).append("base_category2 c2 ON c2.id=c3.category2_id AND c2.is_deleted=0 LEFT JOIN ")
                .append(catalog).append("album_stat s ON s.album_id=a.id AND s.stat_type='0401' AND s.is_deleted=0")
                .append(publicWhere());
        if (category3Id != null) { sql.append(" AND a.category3_id=?"); args.add(category3Id); }
        if (categoryIds != null) sql.append(" AND a.category3_id IN (").append(placeholders(categoryIds, args)).append(')');
        if (albumIds != null) sql.append(" AND a.id IN (").append(placeholders(albumIds, args)).append(')');
        sql.append(" ORDER BY plays DESC,t.id ASC LIMIT ?");
        args.add(limit);
        return jdbc.query(sql.toString(), (row, index) -> new Candidate(row.getLong("track_id"), row.getLong("album_id"),
                plain(row.getString("track_title")), plain(row.getString("album_title")), blank(row.getString("cover_url")),
                row.getLong("category3_id"), row.getLong("category2_id"), row.getLong("category1_id"),
                plain(row.getString("category_name")), row.getInt("plays"), row.getTimestamp("created_at")), args.toArray());
    }

    private String publicWhere() {
        return " WHERE t.is_deleted=0 AND t.is_open='1' AND t.status='0501'"
                + " AND a.is_deleted=0 AND a.is_open='1' AND a.status='0301' AND a.pay_type='0101'"
                + demoWhere();
    }

    private String demoWhere() {
        return excludeLabeledDemo ? " AND a.album_title NOT LIKE '演示·%' AND t.track_title NOT LIKE '演示片段 %'" : "";
    }

    private String placeholders(Set<Long> ids, List<Object> args) {
        args.addAll(ids);
        return String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
    }

    private List<Candidate> dedupe(List<Candidate> rows) {
        Map<Long, Candidate> unique = new LinkedHashMap<>();
        rows.forEach(row -> unique.putIfAbsent(row.trackId, row));
        return new ArrayList<>(unique.values());
    }

    private Map<Long, Double> popularity(List<Candidate> candidates) {
        Map<Long, List<Candidate>> grouped = new HashMap<>();
        candidates.forEach(item -> grouped.computeIfAbsent(item.category3Id, key -> new ArrayList<>()).add(item));
        Map<Long, Double> result = new HashMap<>();
        for (List<Candidate> group : grouped.values()) {
            group.sort(Comparator.comparingInt((Candidate item) -> item.plays).reversed().thenComparingLong(item -> item.trackId));
            int size = group.size();
            for (int index = 0; index < size; index++) {
                result.put(group.get(index).trackId, size == 1 ? 1d : (size - index - 1d) / (size - 1d));
            }
        }
        return result;
    }

    private List<ListenFact> listens(Long userId) {
        Date cutoff = new Date(System.currentTimeMillis() - 90L * 24 * 60 * 60 * 1000);
        List<UserListenProcess> records = mongo.find(Query.query(Criteria.where("userId").is(userId).and("isShow").is(1).and("trackId").gt(0).and("updateTime").gte(cutoff))
                .with(Sort.by(Sort.Direction.DESC, "updateTime")).limit(200), UserListenProcess.class,
                MongoUtil.getCollectionName(MongoUtil.MongoCollectionEnum.USER_LISTEN_PROCESS, userId));
        if (records.isEmpty()) return List.of();
        Map<Long, Date> updates = new LinkedHashMap<>();
        records.forEach(record -> updates.putIfAbsent(record.getTrackId(), record.getUpdateTime()));
        Map<Long, Candidate> tracks = dedupe(queryTracks(updates.keySet())).stream().collect(LinkedHashMap::new, (map, item) -> map.put(item.trackId, item), Map::putAll);
        List<ListenFact> facts = new ArrayList<>();
        updates.forEach((trackId, updated) -> {
            Candidate track = tracks.get(trackId);
            if (track != null) facts.add(new ListenFact(trackId, track.albumId, track.category3Id, track.category2Id, track.category1Id, updated));
        });
        return facts;
    }

    private List<Candidate> queryTracks(Set<Long> ids) {
        if (ids.isEmpty()) return List.of();
        List<Object> args = new ArrayList<>();
        String sql = "SELECT t.id AS track_id,t.album_id,t.track_title,COALESCE(t.create_time,a.create_time) AS created_at,"
                + "a.album_title,a.category3_id,COALESCE(NULLIF(t.cover_url,''),a.cover_url) AS cover_url,"
                + "c3.name AS category_name,c3.category2_id,c2.category1_id,0 AS plays FROM "
                + catalog + "track_info t JOIN " + catalog + "album_info a ON a.id=t.album_id JOIN "
                + catalog + "base_category3 c3 ON c3.id=a.category3_id AND c3.is_deleted=0 JOIN "
                + catalog + "base_category2 c2 ON c2.id=c3.category2_id AND c2.is_deleted=0"
                + listenWhere() + " AND t.id IN (" + placeholders(ids, args) + ")";
        return jdbc.query(sql, (row, index) -> new Candidate(row.getLong("track_id"), row.getLong("album_id"),
                plain(row.getString("track_title")), plain(row.getString("album_title")), blank(row.getString("cover_url")),
                row.getLong("category3_id"), row.getLong("category2_id"), row.getLong("category1_id"),
                plain(row.getString("category_name")), 0, row.getTimestamp("created_at")), args.toArray());
    }

    private Map<Long, CategoryRef> categories() {
        Map<Long, CategoryRef> result = new HashMap<>();
        jdbc.query("SELECT c3.id,c3.name,c3.category2_id,c2.category1_id FROM " + catalog
                + "base_category3 c3 JOIN " + catalog + "base_category2 c2 ON c2.id=c3.category2_id"
                + " WHERE c3.is_deleted=0 AND c2.is_deleted=0", row -> {
            result.put(row.getLong("id"), new CategoryRef(row.getLong("id"), plain(row.getString("name")), row.getLong("category2_id"), row.getLong("category1_id")));
        });
        return result;
    }

    private Map<Long, Integer> albumCounts(List<ListenFact> listens) {
        Map<Long, Integer> counts = new HashMap<>();
        listens.forEach(item -> counts.merge(item.albumId, 1, Integer::sum));
        return counts;
    }

    private int categoryCount(List<ListenFact> listens, Long category3Id) {
        if (category3Id == null) return 0;
        return (int) listens.stream().filter(item -> item.category3Id == category3Id).count();
    }

    private boolean heardWithin(List<ListenFact> listens, long trackId, int days) {
        Date cutoff = new Date(System.currentTimeMillis() - days * 24L * 60 * 60 * 1000);
        return listens.stream().anyMatch(item -> item.trackId == trackId && item.updatedAt != null && !item.updatedAt.before(cutoff));
    }

    private double freshness(Date createdAt) {
        if (createdAt == null) return 0;
        long age = Duration.between(createdAt.toInstant(), Instant.now()).toDays();
        if (age <= 0) return 1;
        if (age >= 30) return 0;
        return 1d - age / 30d;
    }

    private OfficialPlaylist read(String key) {
        try {
            String value = redis.opsForValue().get(key);
            return value == null ? null : validateSnapshot(json.readValue(value, OfficialPlaylist.class));
        } catch (Exception failure) {
            throw new GuiguException(503, "推荐快照暂不可用");
        }
    }

    private OfficialPlaylist validateSnapshot(OfficialPlaylist snapshot) {
        if (snapshot.tracks().isEmpty()) return snapshot;
        List<Object> args = new ArrayList<>();
        Set<Long> ids = new HashSet<>();
        snapshot.tracks().forEach(track -> ids.add(track.trackId()));
        String sql = "SELECT t.id,t.album_id FROM " + catalog + "track_info t JOIN " + catalog
                + "album_info a ON a.id=t.album_id" + publicWhere() + " AND t.id IN (" + placeholders(ids, args) + ")";
        Map<Long, Long> eligible = new HashMap<>();
        jdbc.query(sql, row -> { eligible.put(row.getLong("id"), row.getLong("album_id")); }, args.toArray());
        List<OfficialPlaylist.Track> tracks = new ArrayList<>();
        for (OfficialPlaylist.Track track : snapshot.tracks()) {
            if (!Long.valueOf(track.albumId()).equals(eligible.get(track.trackId()))) continue;
            tracks.add(new OfficialPlaylist.Track(tracks.size() + 1, track.trackId(), track.albumId(), track.title(),
                    track.albumTitle(), track.coverUrl(), track.categoryName(), track.reason(), track.path()));
        }
        if (tracks.size() == snapshot.tracks().size()) return snapshot;
        String note = snapshot.explanation() + " 本次读取已移除不再符合公开免费条件或被隔离的演示声音，未自动刷新补齐。";
        return new OfficialPlaylist(snapshot.kind(), snapshot.title(), tracks.size() < 8 ? "insufficient" : snapshot.basis(),
                note, snapshot.category3Id(), snapshot.categoryName(), snapshot.periodKey(), snapshot.generatedAt(),
                snapshot.refreshed(), snapshot.refreshAvailable(), snapshot.examinedListens(), tracks);
    }

    private void write(String key, OfficialPlaylist playlist, Duration ttl) {
        try { redis.opsForValue().set(key, json.writeValueAsString(playlist), ttl); }
        catch (Exception failure) { throw new GuiguException(503, "推荐快照暂不可用"); }
    }

    private String key(Long userId, Kind kind, Long category3Id, String period, boolean refresh) {
        return (excludeLabeledDemo ? "bw:official-playlist:v2-clean:" : "bw:official-playlist:v1:")
                + userId + ':' + kind.wire + ':' + (category3Id == null ? 0 : category3Id) + ':' + period + (refresh ? ":refresh" : "");
    }

    private String refreshMark(Long userId, Kind kind, Long category3Id, String period) {
        return "bw:official-playlist:v1:" + userId + ':' + kind.wire + ':'
                + (category3Id == null ? 0 : category3Id) + ':' + period + ":used";
    }

    private String period(Kind kind, Long category3Id) {
        LocalDate today = date();
        if (kind == Kind.RADAR) return today.get(WeekFields.ISO.weekBasedYear()) + "-W" + String.format("%02d", today.get(WeekFields.ISO.weekOfWeekBasedYear()));
        return kind == Kind.STYLE ? today + ":" + category3Id : today.toString();
    }

    private LocalDate date() { return LocalDate.now(ZONE); }

    private String title(Kind kind, String categoryName) {
        return switch (kind) {
            case DAILY -> "每日推荐";
            case RADAR -> "私人雷达";
            case STYLE -> categoryName + " · 风格歌单";
        };
    }

    private OfficialPlaylist retouch(OfficialPlaylist source, boolean refreshAvailable) {
        return new OfficialPlaylist(source.kind(), source.title(), source.basis(), source.explanation(), source.category3Id(),
                source.categoryName(), source.periodKey(), source.generatedAt(), source.refreshed(), refreshAvailable,
                source.examinedListens(), source.tracks());
    }

    private String listenWhere() {
        return " WHERE t.is_deleted=0 AND t.is_open='1' AND t.status='0501'"
                + " AND a.is_deleted=0 AND a.is_open='1' AND a.status='0301'" + demoWhere();
    }

    private String explanation(Kind kind, boolean personal, boolean styleHistory) {
        if (kind == Kind.RADAR) return personal ? "从相邻分类和同专辑未听声音中探索，并排除今日每日推荐。" : "近期公开收听不足，本次按公开热度探索，不是个人口味。";
        if (kind == Kind.STYLE && !styleHistory) return "你在该分类没有近期收听，本次只按该分类的公开热度排列。";
        return personal ? "按近90天公开收听的分类和重复专辑排序，并降低近期已听声音。" : "近90天公开收听不足5条，本次按公开热度排列，不是个人口味。";
    }

    private String plain(String value) {
        String text = value == null ? "" : value.replaceAll("[\\p{Cc}]", " ").strip();
        return text.substring(0, Math.min(text.length(), 200));
    }

    private String blank(String value) {
        String text = plain(value);
        return text.isBlank() ? null : text;
    }

    private enum Kind {
        DAILY, RADAR, STYLE;
        static Kind parse(String value) {
            try { return Kind.valueOf(value.toUpperCase()); }
            catch (RuntimeException failure) { throw new GuiguException(400, "推荐歌单类型无效"); }
        }
        final String wire = name().toLowerCase();
    }

    private record CategoryRef(long id, String name, long category2Id, long category1Id) { }
    private record ListenFact(long trackId, long albumId, long category3Id, long category2Id, long category1Id, Date updatedAt) { }
    private record Candidate(long trackId, long albumId, String title, String albumTitle, String coverUrl,
                             long category3Id, long category2Id, long category1Id, String categoryName, int plays, Date createdAt) { }
    private record Scored(Candidate candidate, double score, String reason) { }
}
