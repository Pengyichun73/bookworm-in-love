package com.peng.tingshu.user.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.user.client.ListeningAccessClient;
import com.peng.tingshu.user.study.StudyListening;
import com.peng.tingshu.vo.album.TrackDetailVo;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

@Service
@EnableScheduling
public class ListeningActivityService {
    private static final Logger LOG = LoggerFactory.getLogger(ListeningActivityService.class);
    private static final String EVENTS = "listening_activity_event";
    private static final String DAILY = "listening_daily_summary";
    private static final String DIRTY = "listening_activity_dirty";
    private static final String COVERAGE = "listening_activity_coverage";
    private static final int VERSION = 1;
    public record Event(String sessionId, Long sequence, String type, Long trackId, Long albumId,
                        Long elapsedMs, Long positionStartMs, Long positionEndMs, Double playbackRate, Long clientEndedAt,
                        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
                        StudyListening.Context study) {
        public Event(String sessionId, Long sequence, String type, Long trackId, Long albumId,
                     Long elapsedMs, Long positionStartMs, Long positionEndMs, Double playbackRate, Long clientEndedAt) {
            this(sessionId, sequence, type, trackId, albumId, elapsedMs, positionStartMs, positionEndMs,
                    playbackRate, clientEndedAt, null);
        }
    }
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private StudyListening study;
    public record Batch(List<Event> events) { }
    private final MongoTemplate mongo;
    private final StringRedisTemplate redis;
    private final ListeningAccessClient access;
    private final ObjectMapper json;
    private final boolean enabled;
    private final ZoneId zone;
    private final long clockSkewMs;
    private final long positionToleranceMs;
    private volatile boolean indexesReady;
    private final ThreadLocal<String> lease = new ThreadLocal<>();
    private final ThreadLocal<Long> deadline = new ThreadLocal<>();

    public ListeningActivityService(MongoTemplate mongo, StringRedisTemplate redis, ListeningAccessClient access, ObjectMapper json,
            @Value("${listening.statistics.enabled:false}") boolean enabled,
            @Value("${listening.statistics.zone:Asia/Shanghai}") String zone,
            @Value("${listening.statistics.clock-skew-ms:5000}") long clockSkewMs,
            @Value("${listening.statistics.position-tolerance-ms:1500}") long positionToleranceMs) {
        this.mongo = mongo; this.redis = redis; this.access = access; this.json = json; this.enabled = enabled;
        this.zone = ZoneId.of(zone); this.clockSkewMs = Math.max(0, Math.min(300000, clockSkewMs));
        this.positionToleranceMs = Math.max(0, Math.min(3000, positionToleranceMs));
    }

    private synchronized void indexes() {
        if (indexesReady) return;
        mongo.indexOps(EVENTS).ensureIndex(new Index().on("userId", Sort.Direction.ASC).on("sessionId", Sort.Direction.ASC).on("sequence", Sort.Direction.ASC).unique());
        mongo.indexOps(EVENTS).ensureIndex(new Index().on("userId", Sort.Direction.ASC).on("dayKeys", Sort.Direction.ASC));
        mongo.indexOps(EVENTS).ensureIndex(new Index().on("receivedAt", Sort.Direction.ASC));
        mongo.indexOps(EVENTS).ensureIndex(new Index().on("expiresAt", Sort.Direction.ASC).expire(0));
        mongo.indexOps(DAILY).ensureIndex(new Index().on("userId", Sort.Direction.ASC).on("date", Sort.Direction.ASC).on("metricVersion", Sort.Direction.ASC).unique());
        mongo.indexOps(DAILY).ensureIndex(new Index().on("expiresAt", Sort.Direction.ASC).expire(0));
        mongo.indexOps(DIRTY).ensureIndex(new Index().on("changedAt", Sort.Direction.ASC));
        indexesReady = true;
    }

    private void requireEnabled() { if (!enabled) throw new GuiguException(503, "收听统计采集未启用，原播放与断点功能不受影响"); indexes(); }
    private String lock(long userId) {
        String token = UUID.randomUUID().toString();
        if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent("listening:lock:" + userId, token, 120, TimeUnit.SECONDS))) throw new GuiguException(429, "统计正在处理，请稍后重试");
        lease.set(token); deadline.set(System.nanoTime() + TimeUnit.SECONDS.toNanos(45));
        return token;
    }
    private void requireLease(long userId) {
        if (deadline.get() == null || System.nanoTime() >= deadline.get() || !Objects.equals(lease.get(), redis.opsForValue().get("listening:lock:" + userId))) throw new GuiguException(503, "统计处理租约已失效，未继续写入；请保留原编号重传");
    }
    private void unlock(long userId, String token) {
        lease.remove(); deadline.remove();
        redis.execute(new DefaultRedisScript<>("if redis.call('get',KEYS[1])==ARGV[1] then return redis.call('del',KEYS[1]) else return 0 end", Long.class), List.of("listening:lock:" + userId), token);
    }
    private String hash(Event event) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.writeValueAsString(event).getBytes(StandardCharsets.UTF_8))); }
        catch (Exception failure) { throw new IllegalStateException("统计事件摘要生成失败", failure); }
    }
    private String validate(Event event, long now) {
        if (event == null || event.sessionId() == null || !event.sessionId().matches("[0-9a-fA-F-]{36}") || event.sequence() == null || event.sequence() < 0 || event.sequence() > 1000000) return "invalid_identity";
        try { UUID.fromString(event.sessionId()); } catch (IllegalArgumentException failure) { return "invalid_session"; }
        if (!Set.of("start", "sample", "pause", "seek", "buffering", "end").contains(event.type() == null ? "" : event.type())) return "invalid_type";
        if (event.trackId() == null || event.albumId() == null || event.trackId() <= 0 || event.albumId() <= 0 || event.elapsedMs() == null || event.elapsedMs() < 0 || event.elapsedMs() > 86400000 || event.positionStartMs() == null || event.positionEndMs() == null || event.positionStartMs() < 0 || event.positionEndMs() < 0 || event.playbackRate() == null || !Double.isFinite(event.playbackRate()) || event.playbackRate() < .75 || event.playbackRate() > 2 || event.clientEndedAt() == null || event.clientEndedAt() < now - 7 * 86400000L || event.clientEndedAt() > now + 300000) return "invalid_range";
        return null;
    }
    private List<String> days(long start, long end) {
        String first = Instant.ofEpochMilli(start).atZone(zone).toLocalDate().toString();
        String last = Instant.ofEpochMilli(Math.max(start, end - 1)).atZone(zone).toLocalDate().toString();
        return first.equals(last) ? List.of(first) : List.of(first, last);
    }
    private void dirty(long userId, String date) {
        requireLease(userId);
        mongo.upsert(Query.query(Criteria.where("_id").is(userId + ":" + date)), new Update().set("userId", userId).set("date", date).set("version", UUID.randomUUID().toString()).set("changedAt", new Date()), DIRTY);
    }

    public Map<String, Object> ingest(long userId, Batch batch) {
        requireEnabled();
        if (batch == null || batch.events() == null || batch.events().isEmpty() || batch.events().size() > 20) throw new GuiguException(400, "每批须包含 1～20 条事件");
        Long requests = redis.execute(new DefaultRedisScript<>("local n=redis.call('incr',KEYS[1]); if n==1 then redis.call('expire',KEYS[1],120) end; return n", Long.class), List.of("listening:rate:" + userId + ":" + System.currentTimeMillis() / 60000));
        if (requests == null || requests > 120) throw new GuiguException(429, "统计上报过于频繁");
        String token = lock(userId);
        try {
            List<Object> accepted = new ArrayList<>(), duplicates = new ArrayList<>(), rejected = new ArrayList<>();
            Map<Long, TrackDetailVo> details = new HashMap<>();
            var practice = study == null ? null : study.batch(userId, batch.events());
            Set<Long> inaccessible = new HashSet<>();
            Date now = new Date();
            Document coverage = mongo.findById(String.valueOf(userId), Document.class, COVERAGE);
            long erasedBefore = coverage != null && coverage.getDate("erasedBefore") != null ? coverage.getDate("erasedBefore").getTime() : 0;
            for (Event event : batch.events()) {
                String invalid = validate(event, now.getTime());
                if (invalid != null) { rejected.add(Map.of("sequence", event == null || event.sequence() == null ? -1 : event.sequence(), "reason", invalid)); continue; }
                Map<String, Object> identity = Map.of("sessionId", event.sessionId(), "sequence", event.sequence());
                if (event.clientEndedAt() <= erasedBefore) { rejected.add(Map.of("event", identity, "reason", "before_erasure")); continue; }
                String digest = hash(event);
                Query unique = Query.query(Criteria.where("userId").is(userId).and("sessionId").is(event.sessionId()).and("sequence").is(event.sequence()));
                Document previous = mongo.findOne(unique, Document.class, EVENTS);
                if (previous != null) {
                    if (digest.equals(previous.getString("contentHash"))) {
                        for (String date : previous.getList("dayKeys", String.class)) dirty(userId, date);
                        duplicates.add(identity);
                    } else rejected.add(Map.of("event", identity, "reason", "identity_conflict"));
                    continue;
                }
                TrackDetailVo detail = details.get(event.trackId());
                if (inaccessible.contains(event.trackId())) { rejected.add(Map.of("event", identity, "reason", "content_unavailable")); continue; }
                if (detail == null) {
                    var response = access.detail(event.trackId());
                    if (response != null && Set.of(400, 401, 403, 404).contains(response.getCode())) {
                        inaccessible.add(event.trackId()); rejected.add(Map.of("event", identity, "reason", "content_unavailable")); continue;
                    }
                    if (response == null || !Integer.valueOf(200).equals(response.getCode()) || response.getData() == null) throw new GuiguException(503, "播放权限核对暂不可用，未确认的事件可以原编号重传");
                    detail = response.getData(); details.put(event.trackId(), detail);
                }
                if (!detail.playable() || !Objects.equals(detail.albumId(), event.albumId()) || detail.mediaDuration() == null || event.positionStartMs() > detail.mediaDuration().doubleValue() * 1000 + positionToleranceMs || event.positionEndMs() > detail.mediaDuration().doubleValue() * 1000 + positionToleranceMs) {
                    rejected.add(Map.of("event", identity, "reason", "access_or_media_mismatch")); continue;
                }
                String reason = "observed";
                long eligible = event.elapsedMs();
                if (event.type().equals("start") || event.type().equals("seek")) { eligible = 0; reason = "boundary"; }
                else if (event.elapsedMs() > 15000 || Math.abs(event.positionEndMs() - event.positionStartMs() - event.elapsedMs() * event.playbackRate()) > positionToleranceMs || event.positionEndMs() < event.positionStartMs()) { eligible = 0; reason = "discontinuous"; }
                if (eligible > 0 && Math.abs(event.clientEndedAt() - now.getTime()) > clockSkewMs) { eligible = 0; reason = "clock_uncertain"; }
                long start = event.clientEndedAt() - Math.min(event.elapsedMs(), 15000);
                List<String> dates = days(start, event.clientEndedAt());
                Document document = new Document("userId", userId).append("sessionId", event.sessionId()).append("sequence", event.sequence()).append("type", event.type())
                        .append("trackId", event.trackId()).append("albumId", event.albumId()).append("elapsedMs", event.elapsedMs()).append("positionStartMs", event.positionStartMs()).append("positionEndMs", event.positionEndMs())
                        .append("playbackRate", event.playbackRate()).append("clientEndedAt", event.clientEndedAt()).append("intervalStart", start).append("eligibleMs", eligible).append("reason", reason)
                        .append("receivedAt", now).append("expiresAt", new Date(now.getTime() + 7 * 86400000L)).append("contentHash", digest).append("metricVersion", VERSION).append("dayKeys", dates);
                if (practice != null && event.study() != null) practice.mark(event, document);
                requireLease(userId);
                Document latestCoverage = mongo.findById(String.valueOf(userId), Document.class, COVERAGE);
                if (latestCoverage != null && latestCoverage.getDate("erasedBefore") != null && event.clientEndedAt() <= latestCoverage.getDate("erasedBefore").getTime()) { rejected.add(Map.of("event", identity, "reason", "before_erasure")); continue; }
                try { mongo.insert(document, EVENTS); accepted.add(identity); }
                catch (DuplicateKeyException failure) { throw new GuiguException(409, "事件编号已存在，请按原内容重传"); }
                if (study != null && document.containsKey("study")) study.discardObsolete(userId, document);
                for (String date : dates) dirty(userId, date);
                mongo.upsert(Query.query(Criteria.where("_id").is(String.valueOf(userId))), new Update().setOnInsert("firstObservedAt", now), COVERAGE);
                mongo.updateFirst(Query.query(Criteria.where("_id").is(String.valueOf(userId)).and("firstObservedAt").exists(false)), new Update().set("firstObservedAt", now), COVERAGE);
            }
            return Map.of("accepted", accepted, "duplicates", duplicates, "rejected", rejected, "metricVersion", VERSION);
        } finally { unlock(userId, token); }
    }

    private void rebuild(long userId, Document job) {
        requireLease(userId);
        LocalDate date = LocalDate.parse(job.getString("date"));
        long dayStart = date.atStartOfDay(zone).toInstant().toEpochMilli(), dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
        if (dayStart < System.currentTimeMillis() - 7 * 86400000L) {
            mongo.remove(Query.query(Criteria.where("_id").is(job.get("_id")).and("version").is(job.get("version"))), DIRTY);
            return;
        }
        List<Document> events = mongo.find(Query.query(Criteria.where("userId").is(userId).and("dayKeys").is(date.toString())).with(Sort.by("sessionId", "sequence")).limit(10001), Document.class, EVENTS);
        if (events.isEmpty()) { mongo.remove(Query.query(Criteria.where("_id").is(job.get("_id")).and("version").is(job.get("version"))), DIRTY); return; }
        if (events.size() > 10000) throw new GuiguException(503, "当日统计事件超过当前重算预算，保留待处理状态");
        Map<String, Document> previous = new HashMap<>();
        List<long[]> intervals = new ArrayList<>();
        List<StudyListening.Slice> slices = study == null ? null : new ArrayList<>();
        int invalid = 0;
        for (Document event : events) {
            String session = event.getString("sessionId");
            Document before = previous.put(session, event);
            boolean adjacent = before != null && number(before, "sequence") + 1 == number(event, "sequence") && Objects.equals(before.get("trackId"), event.get("trackId"));
            if (before == null && number(event, "sequence") > 0) {
                before = mongo.findOne(Query.query(Criteria.where("userId").is(userId).and("sessionId").is(session).and("sequence").is(number(event, "sequence") - 1)), Document.class, EVENTS);
                adjacent = before != null && Objects.equals(before.get("trackId"), event.get("trackId"));
            }
            boolean continuous = adjacent && Math.abs(number(before, "positionEndMs") - number(event, "positionStartMs")) <= positionToleranceMs
                    && Math.abs(number(before, "clientEndedAt") - number(event, "intervalStart")) <= positionToleranceMs;
            if (number(event, "eligibleMs") > 0 && continuous) {
                long start = Math.max(dayStart, number(event, "intervalStart")), end = Math.min(dayEnd, number(event, "clientEndedAt"));
                if (end > start) intervals.add(new long[]{start, end});
                if (slices != null && event.containsKey("study")) {
                    // 模式或选区切换须重新建立基线，普通播放的相邻性判断保持原样。
                    boolean same = Objects.equals(before.get("study"), event.get("study"));
                    slices.add(new StudyListening.Slice(event, same ? start : end, end));
                }
            } else {
                if (!"boundary".equals(event.getString("reason")) && (number(event, "elapsedMs") > 0 || !adjacent)) invalid++;
                if (slices != null && event.containsKey("study")) slices.add(new StudyListening.Slice(event, 0, 0));
            }
        }
        intervals.sort(Comparator.comparingLong(interval -> interval[0]));
        long total = 0, left = -1, right = -1;
        for (long[] interval : intervals) {
            if (left < 0) { left = interval[0]; right = interval[1]; }
            else if (interval[0] <= right) right = Math.max(right, interval[1]);
            else { total += right - left; left = interval[0]; right = interval[1]; }
        }
        if (left >= 0) total += right - left;
        Update summary = new Update().set("userId", userId).set("date", date.toString()).set("metricVersion", VERSION).set("eligibleWallMs", total)
                .set("eventCount", events.size()).set("invalidIntervals", invalid).set("status", invalid > 0 ? "incomplete" : "reported")
                .set("computedAt", new Date()).set("expiresAt", Date.from(date.plusDays(366).atStartOfDay(zone).toInstant()));
        requireLease(userId);
        mongo.upsert(Query.query(Criteria.where("userId").is(userId).and("date").is(date.toString()).and("metricVersion").is(VERSION)), summary, DAILY);
        if (slices != null && !slices.isEmpty()) study.rebuild(userId, date.toString(), slices);
        mongo.remove(Query.query(Criteria.where("_id").is(job.get("_id")).and("version").is(job.get("version"))), DIRTY);
    }
    private long number(Document document, String field) { return ((Number) document.get(field)).longValue(); }

    public Map<String, Object> statistics(long userId, LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from) || java.time.temporal.ChronoUnit.DAYS.between(from, to) >= 366) throw new GuiguException(400, "查询范围须为 1～366 天");
        if (!enabled) return Map.of("enabled", false, "metricVersion", VERSION, "days", List.of(), "timezone", zone.getId());
        indexes();
        {
            Map<String, Document> summaries = new HashMap<>();
            for (Document summary : mongo.find(Query.query(Criteria.where("userId").is(userId).and("date").gte(from.toString()).lte(to.toString()).and("metricVersion").is(VERSION)), Document.class, DAILY)) summaries.put(summary.getString("date"), summary);
            Set<String> pending = new HashSet<>();
            for (Document job : mongo.find(Query.query(Criteria.where("userId").is(userId)), Document.class, DIRTY)) pending.add(job.getString("date"));
            List<Map<String, Object>> days = new ArrayList<>();
            for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
                Document summary = summaries.get(date.toString());
                Map<String, Object> row = new LinkedHashMap<>(); row.put("date", date.toString());
                row.put("eligibleWallMs", summary == null || pending.contains(date.toString()) ? null : summary.get("eligibleWallMs"));
                row.put("status", pending.contains(date.toString()) ? "pending" : summary == null ? "unknown" : summary.getString("status"));
                row.put("computedAt", summary == null ? null : summary.getDate("computedAt"));
                days.add(row);
            }
            Document coverage = mongo.findById(String.valueOf(userId), Document.class, COVERAGE);
            Map<String, Object> result = new LinkedHashMap<>(); result.put("enabled", true); result.put("metricVersion", VERSION); result.put("timezone", zone.getId());
            result.put("firstObservedAt", coverage == null ? null : coverage.getDate("firstObservedAt")); result.put("days", days);
            result.put("scope", "客户端上报并通过区间校验的墙钟播放时长；仅覆盖收到的事件，不证明全天或用户注意力，未知日期不补零");
            return result;
        }
    }

    public void erase(long userId) {
        requireEnabled(); String token = lock(userId);
        try {
            requireLease(userId);
            Date cutoff = new Date();
            mongo.upsert(Query.query(Criteria.where("_id").is(String.valueOf(userId))), new Update().set("erasedBefore", cutoff).unset("firstObservedAt"), COVERAGE);
            for (String collection : List.of(EVENTS, DAILY, DIRTY)) mongo.remove(Query.query(Criteria.where("userId").is(userId)), collection);
            if (study != null) study.erase(userId, cutoff);
        } finally { unlock(userId, token); }
    }

    @Scheduled(initialDelay = 30000, fixedDelay = 60000)
    public void aggregatePending() {
        if (!enabled) return;
        try {
            indexes();
            for (Document job : mongo.find(new Query().with(Sort.by("changedAt")).limit(50), Document.class, DIRTY)) {
                long userId = number(job, "userId"); String token = null;
                try { token = lock(userId); rebuild(userId, job); }
                catch (Exception failure) { LOG.warn("收听统计重算未完成，保留待处理项: {}", failure.getClass().getSimpleName()); }
                finally { if (token != null) unlock(userId, token); }
            }
        } catch (Exception failure) { LOG.warn("收听统计任务暂不可用: {}", failure.getClass().getSimpleName()); }
    }

    @Scheduled(initialDelay = 60000, fixedDelay = 600000)
    public void repairDirtyMarkers() {
        if (!enabled) return;
        try {
            indexes();
            var aggregation = org.springframework.data.mongodb.core.aggregation.Aggregation.newAggregation(
                    org.springframework.data.mongodb.core.aggregation.Aggregation.match(Criteria.where("receivedAt").gte(new Date(System.currentTimeMillis() - 7 * 86400000L))),
                    org.springframework.data.mongodb.core.aggregation.Aggregation.unwind("dayKeys"),
                    org.springframework.data.mongodb.core.aggregation.Aggregation.group("userId", "dayKeys"),
                    org.springframework.data.mongodb.core.aggregation.Aggregation.limit(10001));
            var groups = mongo.aggregate(aggregation, EVENTS, Document.class).getMappedResults();
            if (groups.size() > 10000) { LOG.warn("收听统计补扫超过当前预算，需处理积压"); return; }
            for (Document group : groups) {
                Document identity = group.get("_id", Document.class);
                long userId = number(identity, "userId");
                String token = null;
                try {
                    token = lock(userId);
                    if (mongo.exists(Query.query(Criteria.where("userId").is(userId).and("dayKeys").is(identity.getString("dayKeys"))), EVENTS)) dirty(userId, identity.getString("dayKeys"));
                } finally { if (token != null) unlock(userId, token); }
            }
        } catch (Exception failure) { LOG.warn("收听统计补扫未完成: {}", failure.getClass().getSimpleName()); }
    }
}
