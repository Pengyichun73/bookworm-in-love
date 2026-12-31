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
import org.bson.types.ObjectId;
import org.springframework.data.domain.Sort;
import java.util.function.Function;
import java.math.BigDecimal;

@Component
@StudyEnabled
final class StudyHistory {
    private final StudyStore store;
    private final StudyAccess access;

    StudyHistory(StudyStore store, StudyAccess access) { this.store = store; this.access = access; }

    record Page(List<?> items, String nextCursor) {}
    record GradeView(long count, Score first, Score latest, Score best) {
        GradeView(Grades g) { this(g.count, g.first, g.latest, g.best); }
    }
    record HistoryRow(String requestId, long trackId, long revisionId, int cueIndex, Score score,
                      BigDecimal accuracy, GradeView independent, GradeView revealed) {}
    record ReviewRow(String id, long trackId, long revisionId, int cueIndex, boolean automatic, boolean favorite,
                     long errors, long streak, Mastery mastery, Date updatedAt, StudyAccess.Availability availability) {}

    Page attempts(long user, String cursor, int size) {
        var rows = page(user, cursor, size, Attempt.class, "submittedAt");
        var result = new ArrayList<HistoryRow>();
        for (Attempt a : rows.stream().limit(size).toList()) {
            var summary = store.mongo.findOne(query(StudyStore.active(a).and("revisionId").is(a.revisionId)
                    .and("cueIndex").is(a.cueIndex)), CueSummary.class);
            if (!store.visible(a)) continue;
            result.add(new HistoryRow(a.requestId, a.trackId, a.revisionId, a.cueIndex, a.score,
                    StudyScoring.percent(a.score.numerator(), a.score.referenceLength()),
                    summary == null ? null : new GradeView(summary.independent),
                    summary == null ? null : new GradeView(summary.revealed)));
        }
        return new Page(result, cursor(rows, size, a -> a.submittedAt));
    }

    Page reviews(long user, String cursor, int size) {
        var rows = page(user, cursor, size, ReviewItem.class, "updatedAt");
        var batch = access.batch(user, rows.stream().map(i -> i.trackId).toList());
        var result = new ArrayList<ReviewRow>();
        for (var i : rows.stream().limit(size).toList()) {
            var status = batch.status(i.trackId, i.revisionId);
            if (store.visible(i)) result.add(new ReviewRow(i.id.toHexString(), i.trackId, i.revisionId,
                    i.cueIndex, i.automatic, i.favorite, i.errors, i.streak, i.mastery, i.updatedAt, status));
        }
        return new Page(result, cursor(rows, size, i -> i.updatedAt));
    }

    private <T extends Cue> List<T> page(long user, String cursor, int size, Class<T> type, String field) {
        if (size < 1 || size > 50) throw INVALID_RANGE.failure();
        var filter = where("userId").is(user).and("accountEpoch").is(store.epochs(user, null).accountEpoch());
        if (type == Attempt.class) filter.and("expiresAt").gt(new Date());
        if (cursor != null) {
            if (!cursor.matches("[0-9]{1,18}-[0-9a-f]{24}")) throw INVALID_RANGE.failure();
            var parts = cursor.split("-");
            Date at = new Date(Long.parseLong(parts[0]));
            filter.orOperator(where(field).lt(at), where(field).is(at).and("_id").lt(new ObjectId(parts[1])));
        }
        var rows = store.mongo.find(query(filter).with(Sort.by(Sort.Direction.DESC, field, "_id")).limit(size + 1), type);
        return rows;
    }

    private <T extends Cue> String cursor(List<T> rows, int size, Function<T, Date> timestamp) {
        if (rows.size() <= size) return null;
        T last = rows.get(size - 1);
        return timestamp.apply(last).getTime() + "-" + last.id.toHexString();
    }
}
