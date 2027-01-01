package com.peng.tingshu.user.study;

import java.util.*;
import org.springframework.stereotype.Component;
import static com.peng.tingshu.user.study.StudyCommand.*;
import static com.peng.tingshu.user.study.StudyRecords.*;
import static com.peng.tingshu.user.study.StudyError.*;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.*;
import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;
import com.peng.tingshu.user.service.ListeningActivityService.Event;
import org.bson.Document;
import org.slf4j.LoggerFactory;

@Component
@StudyEnabled
public class StudyListening {
    public record Context(Long accountEpoch, Long trackEpoch, Long revisionId, Integer cueIndex,
                          Integer startIndex, Integer endIndex, Mode mode) {}
    public record Slice(Document event, long start, long end) {}

    private final StudyStore store;
    private final StudyDaily daily;
    private final StudyLock lock;
    private final StudySettings settings;
    private final StudyAccess access;
    private org.bson.types.ObjectId repairAfter;

    StudyListening(StudyStore store, StudyDaily daily, StudyLock lock, StudySettings settings, StudyAccess access) {
        this.store = store;
        this.daily = daily;
        this.lock = lock;
        this.settings = settings;
        this.access = access;
    }

    @FunctionalInterface
    public interface Batch {
        void mark(Event event, Document document);
    }

    public Batch batch(long user, List<Event> events) {
        if (!settings.statistics()) return null;
        var ids = events.stream().filter(e -> e != null && e.study() != null).map(Event::trackId).toList();
        if (ids.isEmpty()) return null;
        var batch = access.batch(user, ids);
        return (event, document) -> mark(user, event, document, batch);
    }

    private void mark(long user, Event event, Document document, StudyAccess.Batch batch) {
        Context c = event.study();
        if (!settings.statistics() || c == null || c.mode() == null) return;
        try {
            var epochs = store.epochs(user, event.trackId());
            if (!Objects.equals(c.accountEpoch(), epochs.accountEpoch()) || !Objects.equals(c.trackEpoch(), epochs.trackEpoch())
                    || event.clientEndedAt() <= epochs.cutoff()) return;
            var material = batch.require(event.trackId());
            material.check(c.revisionId(), c.cueIndex());
            StudyRanges.check(c.startIndex(), c.endIndex(), material.cues().size());
            document.put("study", new Document("accountEpoch", c.accountEpoch()).append("trackEpoch", c.trackEpoch())
                    .append("revisionId", c.revisionId()).append("mode", c.mode().name())
                    .append("startIndex", c.startIndex()).append("endIndex", c.endIndex()));
        } catch (RuntimeException unavailable) {
            LoggerFactory.getLogger(StudyListening.class).debug("精听标记未通过核验，保留普通收听");
        }
    }

    public void discardObsolete(long user, Document event) {
        var marker = event.get("study", Document.class);
        if (marker == null) return;
        try {
            var epochs = store.epochs(user, event.getLong("trackId"));
            if (Objects.equals(marker.get("accountEpoch"), epochs.accountEpoch())
                    && Objects.equals(marker.get("trackEpoch"), epochs.trackEpoch())) return;
            // 标记核验与普通事件入库之间可能已清除。保留普通摘要及判重身份。
            store.mongo.updateFirst(query(where("userId").is(user).and("sessionId").is(event.get("sessionId"))
                    .and("sequence").is(event.get("sequence")).and("study").is(marker)),
                    new Update().unset("study"), "listening_activity_event");
        } catch (RuntimeException failure) {
            LoggerFactory.getLogger(StudyListening.class).warn("精听标记待重算核对，异常类型 {}", failure.getClass().getSimpleName());
        }
    }

    public void rebuild(long user, String date, List<Slice> slices) {
        if (!settings.statistics()) return;
        try {
            lock.run(user, token -> {
                var ordinary = ordinaryCutoff(store.mongo, user);
                if (ordinary != null) eraseLocked(user, ordinary);
                if (!Objects.equals(ordinaryCutoff(store.mongo, user), ordinary)) return null;
                var grouped = new HashMap<Long, List<Interval>>();
                var versions = new HashMap<Long, StudyStore.Epochs>();
                var incomplete = new HashSet<Long>();
                for (var slice : slices) {
                    var event = slice.event;
                    var marker = event.get("study", Document.class);
                    if (marker == null) continue;
                    long track = ((Number) event.get("trackId")).longValue();
                    var epochs = versions.computeIfAbsent(track, id -> store.epochs(user, id));
                    if (!Objects.equals(marker.get("accountEpoch"), epochs.accountEpoch())
                            || !Objects.equals(marker.get("trackEpoch"), epochs.trackEpoch())) continue;
                    long cutoff = Math.max(epochs.cutoff(), ordinary == null ? 0 : ordinary.getTime());
                    if (event.getLong("clientEndedAt") <= cutoff) continue;
                    var parts = grouped.computeIfAbsent(track, ignored -> new ArrayList<>());
                    long start = Math.max(cutoff, slice.start);
                    if (slice.end > start) parts.add(new Interval(start, slice.end));
                    else if (!"boundary".equals(event.getString("reason"))) incomplete.add(track);
                }
                grouped.forEach((track, parts) -> {
                    var epochs = versions.get(track);
                    var row = daily.contribution(user, track, date, epochs.accountEpoch(), epochs.trackEpoch());
                    var merged = StudyDaily.merge(parts);
                    String status = incomplete.contains(track) ? "incomplete" : "reported";
                    if (merged.equals(row.intervals) && status.equals(row.timingStatus)) return;
                    daily.dirty(user, row.accountEpoch, date);
                    row.intervals = merged;
                    row.timingStatus = status;
                    write(row);
                    store.mongo.updateFirst(query(StudyStore.scope(user, null).and("accountEpoch").is(row.accountEpoch)
                            .and("firstObservedAt").exists(false)), new Update().set("firstObservedAt", new Date()), Coverage.class);
                });
                return null;
            });
        } catch (RuntimeException failure) {
            LoggerFactory.getLogger(StudyListening.class).warn("精听区间等待原收听补扫，异常类型 {}", failure.getClass().getSimpleName());
        }
    }

    private void write(DailyTrack row) {
        if (!store.visible(row)) throw RECORDS_CLEARED.failure();
        if (row.id == null) store.mongo.insert(row);
        else {
            var filter = StudyStore.active(row).and("_id").is(row.id).and("lastOrder").is(row.lastOrder)
                    .and("generation").is(row.generation);
            row.generation++;
            store.replace(row, filter);
        }
    }

    static Date ordinaryCutoff(MongoTemplate mongo, long user) {
        var coverage = mongo.findById(String.valueOf(user), Document.class, "listening_activity_coverage");
        return coverage == null ? null : coverage.getDate("erasedBefore");
    }

    public void erase(long user, Date cutoff) {
        try {
            lock.run(user, token -> { eraseLocked(user, cutoff); return null; });
        } catch (RuntimeException failure) {
            // 普通删除已写入截止时间。查询先屏蔽旧时长，后台从同一截止时间恢复。
            LoggerFactory.getLogger(StudyListening.class).warn("派生时长清除待恢复，异常类型 {}", failure.getClass().getSimpleName());
        }
    }

    // 总开关关闭期间不访问学习集合。重新启用后，分批核对普通收听的持久化截止时间。
    @org.springframework.scheduling.annotation.Scheduled(initialDelay = 15000, fixedDelay = 60000)
    public void reconcileErasure() {
        var accounts = where("trackId").is(null);
        if (repairAfter != null) accounts.and("_id").gt(repairAfter);
        var page = store.mongo.find(query(accounts).with(org.springframework.data.domain.Sort.by("_id")).limit(50), Coverage.class);
        for (var account : page) {
            var cutoff = ordinaryCutoff(store.mongo, account.userId);
            if (cutoff != null && (account.listeningErasedBefore == null || account.listeningErasedBefore.before(cutoff)))
                erase(account.userId, cutoff);
            repairAfter = account.id;
        }
        if (page.size() < 50) repairAfter = null;
    }

    private void eraseLocked(long user, Date cutoff) {
        var account = store.coverage(user, null);
        if (account.listeningErasedBefore != null && !account.listeningErasedBefore.before(cutoff)) return;
        var scope = where("userId").is(user).and("accountEpoch").is(account.accountEpoch);
        store.mongo.updateMulti(query(scope.and("timingStatus").ne(null)), new Update()
                .set("intervals", List.of()).unset("timingStatus").inc("generation", 1L), DailyTrack.class);
        store.mongo.updateMulti(query(where("userId").is(user).and("accountEpoch").is(account.accountEpoch)),
                new Update().unset("eligibleWallMs").set("timingStatus", "unknown")
                        .set("dirtyVersion", UUID.randomUUID().toString()).set("changedAt", new Date()), DailySummary.class);
        store.mongo.updateFirst(query(StudyStore.scope(user, null).and("accountEpoch").is(account.accountEpoch)),
                new Update().set("listeningErasedBefore", cutoff), Coverage.class);
    }
}
