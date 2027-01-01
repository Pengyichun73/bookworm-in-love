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
import com.peng.tingshu.common.trace.AuditLogWriter;
import org.bson.Document;
import org.springframework.beans.factory.ObjectProvider;

@Component
@StudyEnabled
final class StudyErasure {
    private final StudyStore store;
    private final StudyDaily daily;
    private final ObjectProvider<AuditLogWriter> audits;

    StudyErasure(StudyStore store, StudyDaily daily, ObjectProvider<AuditLogWriter> audits) {
        this.store = store;
        this.daily = daily;
        this.audits = audits;
    }

    void audit(Request r, String state) {
        audits.ifAvailable(writer -> writer.record(Map.of("action", "STUDY_ERASE_" + state,
                "userId", Long.toString(r.userId), "resourceType", r.trackId == null ? "study_account" : "study_track",
                "resourceId", r.id.toHexString()), state, "study_records"));
    }

    private void checkLease(Request r) {
        if (!store.mongo.exists(query(StudyStore.lease(r)), Request.class)) throw DEPENDENCY_UNAVAILABLE.failure();
    }

    private void advance(Request r) {
        checkLease(r);
        var previous = store.coverage(r.userId, r.trackId);
        if (previous != null && previous.lastClearOrder == r.order) return;
        if (!store.visible(r)) throw RECORDS_CLEARED.failure();
        var change = new Update().set("erasedBefore", r.acceptedAt).set("lastClearOrder", r.order);
        if (r.trackId == null) {
            change.inc("accountEpoch", 1L).unset("firstObservedAt");
        } else {
            change.set("accountEpoch", r.accountEpoch).set("trackEpoch", r.trackEpoch + 1);
        }
        var match = StudyStore.scope(r.userId, r.trackId);
        if (previous == null) {
            store.mongo.upsert(query(match.and("lastClearOrder").exists(false)), change, Coverage.class);
        } else {
            match.and("_id").is(previous.id).and("accountEpoch").is(previous.accountEpoch);
            if (r.trackId != null) match.and("trackEpoch").is(previous.trackEpoch);
            if (store.mongo.updateFirst(query(match), change, Coverage.class).getMatchedCount() != 1)
                throw DEPENDENCY_UNAVAILABLE.failure();
        }
    }

    private Criteria old(Request r) {
        if (r.trackId == null) return where("userId").is(r.userId).and("accountEpoch").lte(r.accountEpoch);
        return StudyStore.scope(r.userId, r.trackId).and("accountEpoch").is(r.accountEpoch).and("trackEpoch").lte(r.trackEpoch);
    }

    private void remove(Request r, Class<?> type, Criteria filter) {
        for (int pageNumber = 0; pageNumber < 4; pageNumber++) {
            checkLease(r);
            var page = query(filter).limit(250);
            page.fields().include("_id");
            var ids = store.mongo.find(page, Document.class, store.mongo.getCollectionName(type)).stream()
                    .map(d -> d.get("_id")).toList();
            if (ids.isEmpty()) return;
            var guarded = new Criteria().andOperator(filter, where("_id").in(ids));
            store.mongo.remove(query(guarded), type);
            if (ids.size() < 250) return;
        }
        // 当前请求保留待恢复状态，释放账号租约，让新版本练习继续。
        if (store.mongo.exists(query(filter), type)) throw DEPENDENCY_UNAVAILABLE.failure();
    }

    void apply(Request r) {
        advance(r);
        if (store.mongo.updateFirst(query(StudyStore.lease(r)), new Update().set("cleanupPending", true),
                Request.class).getMatchedCount() != 1) throw DEPENDENCY_UNAVAILABLE.failure();
        if (r.trackId != null) {
            // 先留下待算依据。即使在删除日贡献后崩溃，也能按剩余声音重算。
            var affected = query(old(r).and("expiresAt").gt(new Date()));
            affected.fields().include("date");
            for (var row : store.mongo.find(affected, DailyTrack.class)) {
                checkLease(r);
                daily.dirty(r.userId, r.accountEpoch, row.date);
            }
        } else {
            remove(r, DailySummary.class, old(r));
            remove(r, Coverage.class, old(r).and("trackId").ne(null));
        }
        for (var type : List.of(Progress.class, Attempt.class, ReviewItem.class, CueSummary.class, DailyTrack.class))
            remove(r, type, old(r));
        remove(r, Request.class, old(r).and("operation").ne(Operation.CLEAR));
        checkLease(r);
        var marker = where("userId").is(r.userId);
        if (r.trackId == null) marker.and("study.accountEpoch").lte(r.accountEpoch);
        else marker.and("trackId").is(r.trackId).and("study.accountEpoch").is(r.accountEpoch)
                .and("study.trackEpoch").lte(r.trackEpoch);
        store.mongo.updateMulti(query(marker), new Update().unset("study"), "listening_activity_event");
    }
}
