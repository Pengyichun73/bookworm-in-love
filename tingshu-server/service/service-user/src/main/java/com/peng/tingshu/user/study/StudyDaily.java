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
import static com.peng.tingshu.user.study.StudySettings.METRIC_VERSION;
import java.time.LocalDate;
import org.springframework.data.domain.Sort;
import org.springframework.scheduling.annotation.Scheduled;
import org.slf4j.LoggerFactory;

@Component
@StudyEnabled
class StudyDaily {
    private final StudyStore store;
    private final StudySettings settings;
    private final StudyLock lock;

    StudyDaily(StudyStore store, StudySettings settings, StudyLock lock) {
        this.store = store;
        this.settings = settings;
        this.lock = lock;
    }

    static Criteria day(long user, String date) {
        return where("userId").is(user).and("date").is(date).and("metricVersion").is(METRIC_VERSION);
    }

    void dirty(long user, long accountEpoch, String date) {
        store.mongo.remove(query(day(user, date).and("accountEpoch").lt(accountEpoch)), DailySummary.class);
        store.mongo.upsert(query(day(user, date).and("accountEpoch").is(accountEpoch)),
                new Update().set("changedAt", new Date()).set("dirtyVersion", UUID.randomUUID().toString())
                        .set("expiresAt", settings.expiresAfterDay(date)), DailySummary.class);
    }

    DailyTrack contribution(long user, long track, String date, long accountEpoch, long trackEpoch) {
        var row = store.mongo.findOne(query(day(user, date).and("trackId").is(track)
                .and("accountEpoch").is(accountEpoch).and("trackEpoch").is(trackEpoch)), DailyTrack.class);
        if (row != null) return row;
        row = new DailyTrack();
        row.userId = user;
        row.accountEpoch = accountEpoch;
        row.trackId = track;
        row.trackEpoch = trackEpoch;
        row.date = date;
        row.metricVersion = METRIC_VERSION;
        row.expiresAt = settings.expiresAfterDay(date);
        return row;
    }

    // 开关只控制聚合和查询。独立成果与可重算的日期依据一起受理。
    void record(Request r) {
        var date = r.acceptedAt.toInstant().atZone(settings.zone()).toLocalDate().toString();
        if (!settings.expiresAfterDay(date).after(new Date())) return;
        var row = contribution(r.userId, r.trackId, date, r.accountEpoch, r.trackEpoch);
        var c = r.command;
        if (row.lastOrder < r.order) {
            var facts = row.practice;
            List<Range> added;
            if (r.operation == Operation.ATTEMPT) {
                var totals = r.score.answerRevealed() ? facts.revealed : facts.independent;
                totals.attempts++;
                totals.denominator += r.score.referenceLength();
                totals.numerator += r.score.numerator();
                added = List.of(new Range(c.cueIndex(), c.cueIndex()));
            } else {
                facts.completedRepeats += Objects.requireNonNullElse(c.completedRepeats(), 0);
                added = r.dailyRanges;
            }
            if (!added.isEmpty()) facts.completed.merge(c.revisionId().toString(), added, StudyRanges::union);
            store.apply(row, r);
        }
        store.requireOwner(r);
        dirty(r.userId, r.accountEpoch, date);
        store.mongo.updateFirst(query(StudyStore.scope(r.userId, null).and("accountEpoch").is(r.accountEpoch)
                .and("firstObservedAt").exists(false)), new Update().set("firstObservedAt", r.acceptedAt), Coverage.class);
    }

    static void add(Totals total, Totals input) {
        if (input == null) return;
        total.attempts += input.attempts;
        total.numerator += input.numerator;
        total.denominator += input.denominator;
    }

    static long count(Collection<List<Range>> groups) {
        return groups.stream().flatMap(List::stream).mapToLong(r -> r.endIndex() - r.startIndex() + 1L).sum();
    }

    static List<Interval> merge(List<Interval> intervals) {
        var out = new ArrayList<Interval>();
        intervals.sort(Comparator.comparingLong(Interval::startMs));
        for (var part : intervals) {
            if (out.isEmpty() || part.startMs() > out.getLast().endMs()) out.add(part);
            else {
                var last = out.removeLast();
                out.add(new Interval(last.startMs(), Math.max(last.endMs(), part.endMs())));
            }
        }
        return out;
    }

    private void rebuild(DailySummary job) {
        if (store.epochs(job.userId, null).accountEpoch() != job.accountEpoch) return;
        var tracks = store.mongo.find(query(day(job.userId, job.date).and("accountEpoch").is(job.accountEpoch)
                .and("expiresAt").gt(new Date())), DailyTrack.class);
        var intervals = new ArrayList<Interval>();
        var independent = new Totals();
        var revealed = new Totals();
        long repeats = 0, cues = 0;
        boolean known = false, partial = false;
        for (var row : tracks) {
            if (!store.visible(row)) continue;
            intervals.addAll(row.intervals);
            known |= row.timingStatus != null;
            partial |= "incomplete".equals(row.timingStatus);
            repeats += row.practice.completedRepeats;
            cues += count(row.practice.completed.values());
            add(independent, row.practice.independent);
            add(revealed, row.practice.revealed);
        }
        var match = where("_id").is(job.id).and("accountEpoch").is(job.accountEpoch).and("dirtyVersion").is(job.dirtyVersion);
        long time = merge(intervals).stream().mapToLong(i -> i.endMs() - i.startMs()).sum();
        var update = new Update().set("eligibleWallMs", known ? time : null)
                .set("timingStatus", !known ? "unknown" : partial ? "incomplete" : "reported")
                .set("completedRepeats", repeats).set("completedCues", cues)
                .set("independent", independent).set("revealed", revealed).set("computedAt", new Date())
                .unset("dirtyVersion").unset("changedAt");
        store.mongo.updateFirst(query(match), update, DailySummary.class);
    }

    @Scheduled(initialDelay = 45000, fixedDelay = 60000)
    public void aggregate() {
        if (!settings.statistics()) return;
        var pending = where("changedAt").exists(true).and("metricVersion").is(METRIC_VERSION).and("expiresAt").gt(new Date());
        for (var job : store.mongo.find(query(pending).with(Sort.by("changedAt")).limit(50), DailySummary.class)) {
            try { lock.run(job.userId, token -> { rebuild(job); return null; }); }
            catch (RuntimeException failure) {
                LoggerFactory.getLogger(StudyDaily.class).warn("学习日汇总待重算，异常类型 {}", failure.getClass().getSimpleName());
            }
        }
    }
}
