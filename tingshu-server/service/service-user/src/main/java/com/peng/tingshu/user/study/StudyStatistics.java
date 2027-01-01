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
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.math.BigDecimal;
import org.springframework.beans.factory.annotation.Value;
import static com.peng.tingshu.user.study.StudySettings.METRIC_VERSION;

@Component
@StudyEnabled
final class StudyStatistics {
    private final StudySettings settings;
    private final StudyStore store;
    private final boolean listening;

    StudyStatistics(StudySettings settings, StudyStore store,
                    @Value("${listening.statistics.enabled:false}") boolean listening) {
        this.settings = settings;
        this.store = store;
        this.listening = listening;
    }

    record Rates(long attempts, long numerator, long denominator, BigDecimal accuracy) {
        Rates(Totals t) { this(t.attempts, t.numerator, t.denominator, StudyScoring.percent(t.numerator, t.denominator)); }
    }
    record Day(String date, String status, String timingStatus, Long eligibleWallMs, Long completedCues,
               Long completedRepeats, Rates independent, Rates revealed) {}

    private Criteria range(long user, long epoch, LocalDate from, LocalDate to) {
        return where("userId").is(user).and("accountEpoch").is(epoch).and("metricVersion").is(METRIC_VERSION)
                .and("date").gte(from.toString()).lte(to.toString()).and("expiresAt").gt(new Date());
    }

    private boolean clearing(long user) {
        return store.mongo.exists(query(where("userId").is(user).and("operation").is(Operation.CLEAR)
                .and("state").nin(State.COMPLETED, State.REJECTED)), Request.class);
    }

    Map<String, Object> statistics(long user, LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from) || ChronoUnit.DAYS.between(from, to) >= 366)
            throw INVALID_RANGE.failure();
        var data = new LinkedHashMap<String, Object>();
        data.put("enabled", settings.statistics());
        data.put("metricVersion", METRIC_VERSION);
        data.put("timezone", settings.zone().getId());
        if (!settings.statistics()) { data.put("days", List.of()); return data; }
        var coverage = store.coverage(user, null);
        long epoch = coverage == null ? 0 : coverage.accountEpoch;
        data.put("firstObservedAt", coverage == null ? null : coverage.firstObservedAt);
        boolean suppressed = clearing(user);
        var summaries = new HashMap<String, DailySummary>();
        if (!suppressed) for (var row : store.mongo.find(query(range(user, epoch, from, to)), DailySummary.class))
            summaries.put(row.date, row);
        var days = new ArrayList<Day>();
        var independent = new Totals();
        var revealed = new Totals();
        var reported = new HashSet<String>();
        var cutoff = listening ? StudyListening.ordinaryCutoff(store.mongo, user) : null;
        var pendingTiming = new HashSet<String>();
        if (listening) {
            var dirty = where("userId").is(user).and("date").gte(from.toString()).lte(to.toString());
            for (var job : store.mongo.find(query(dirty), org.bson.Document.class, "listening_activity_dirty"))
                pendingTiming.add(job.getString("date"));
        }
        for (long offset = 0; offset <= ChronoUnit.DAYS.between(from, to); offset++) {
            String key = from.plusDays(offset).toString();
            var day = summaries.get(key);
            if (day == null || day.dirtyVersion != null || day.computedAt == null) {
                String status = suppressed || day != null ? "pending" : "unknown";
                days.add(new Day(key, status, listening ? status : "disabled", null, null, null, null, null));
                continue;
            }
            boolean fresh = cutoff == null || coverage != null && coverage.listeningErasedBefore != null
                    && !coverage.listeningErasedBefore.before(cutoff);
            String timing = !listening ? "disabled" : pendingTiming.contains(key) ? "pending"
                    : fresh ? day.timingStatus : "unknown";
            days.add(new Day(key, "reported", timing, listening && fresh && !pendingTiming.contains(key) ? day.eligibleWallMs : null,
                    day.completedCues, day.completedRepeats, new Rates(day.independent), new Rates(day.revealed)));
            StudyDaily.add(independent, day.independent);
            StudyDaily.add(revealed, day.revealed);
            reported.add(key);
        }
        var groups = new HashMap<String, List<Range>>();
        var contributions = query(range(user, epoch, from, to));
        contributions.fields().include("date").include("trackId").include("practice.completed");
        if (!reported.isEmpty()) for (var row : store.mongo.find(contributions, DailyTrack.class)) {
            if (reported.contains(row.date))
                row.practice.completed.forEach((rev, ranges) -> groups.merge(row.trackId + ":" + rev, ranges, StudyRanges::union));
        }
        var latest = store.coverage(user, null);
        if ((latest == null ? 0 : latest.nextOrder) != (coverage == null ? 0 : coverage.nextOrder)
                || !suppressed && clearing(user)
                || listening && !Objects.equals(cutoff, StudyListening.ordinaryCutoff(store.mongo, user)))
            throw DEPENDENCY_UNAVAILABLE.failure();
        data.put("days", days);
        data.put("coverage", reported.size() == days.size() ? "reported"
                : days.stream().anyMatch(d -> "pending".equals(d.status())) ? "pending"
                : reported.isEmpty() ? "unknown" : "incomplete");
        data.put("completedCues", reported.isEmpty() ? null : StudyDaily.count(groups.values()));
        data.put("repeatSource", "client");
        data.put("independent", reported.isEmpty() ? null : new Rates(independent));
        data.put("revealed", reported.isEmpty() ? null : new Rates(revealed));
        return data;
    }

    Map<String, Object> overview(long user) {
        var epoch = store.epochs(user, null).accountEpoch();
        var filter = where("userId").is(user).and("accountEpoch").is(epoch);
        long reviews = store.mongo.count(query(filter), ReviewItem.class);
        long mastered = store.mongo.count(query(filter.and("mastery").is(Mastery.MASTERED)), ReviewItem.class);
        var today = LocalDate.now(settings.zone());
        var stats = statistics(user, today, today);
        if (clearing(user) || store.epochs(user, null).accountEpoch() != epoch)
            return Map.of("status", "pending", "enabled", settings.statistics());
        return Map.of("reviews", reviews, "mastered", mastered, "today", stats,
                "status", settings.statistics() ? stats.get("coverage") : "disabled");
    }
}
