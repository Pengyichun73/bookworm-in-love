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
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import java.math.BigDecimal;

@Component
@StudyEnabled
final class StudyRequests {
    private final StudyStore store;
    private final StudyLock lock;
    private final StudyWorker worker;
    private final StudyPayload payload;
    private final StudyAccess access;
    private final StudyProgress progress;
    private final StudyPractice practice;
    private final StudyErasure erasure;

    StudyRequests(StudyStore store, StudyLock lock, StudyWorker worker, StudyPayload payload, StudyAccess access,
                  StudyProgress progress, StudyPractice practice, StudyErasure erasure) {
        this.store = store;
        this.lock = lock;
        this.worker = worker;
        this.payload = payload;
        this.access = access;
        this.progress = progress;
        this.practice = practice;
        this.erasure = erasure;
    }

    record Receipt(String requestId, String status, boolean duplicate, StudyError errorType, Score score,
                   BigDecimal accuracy, ProgressView progress, String reviewId) {}

    private Request find(long user, String id) {
        return store.mongo.findOne(query(where("userId").is(user).and("requestId").is(id)
                .orOperator(where("expiresAt").exists(false), where("expiresAt").gt(new Date()))), Request.class);
    }

    private Receipt receipt(Request row, boolean duplicate, StudyAccess.Batch batch) {
        if (row.operation != Operation.CLEAR && !store.visible(row)) throw RECORDS_CLEARED.failure();
        boolean complete = row.state == State.COMPLETED;
        var score = complete ? row.score : null;
        ProgressView view = complete ? row.progress : null;
        if (view != null) {
            var check = batch == null ? access.batch(row.userId, List.of(row.trackId)) : batch;
            if (!check.status(row.trackId, view.revisionId()).available()) view = null;
            if (!store.visible(row)) throw RECORDS_CLEARED.failure();
        }
        return new Receipt(row.requestId, row.state.name(), duplicate, row.error, score,
                score == null ? null : StudyScoring.percent(score.numerator(), score.referenceLength()),
                view, complete ? row.reviewId : null);
    }

    Receipt lookup(long user, String id) {
        var row = find(user, id);
        if (row == null) return new Receipt(id, "UNKNOWN", false, null, null, null, null, null);
        return receipt(row, false, null);
    }

    Receipt write(long user, Operation operation, Long pathTrack, String target, JsonNode body, StudyAccess.Batch batch) {
        var c = payload.parse(operation, body, pathTrack);
        var digest = payload.hash(user, operation, target, c);
        var materials = batch == null ? access.batch(user, Collections.singletonList(c.trackId())) : batch;
        return lock.run(user, token -> {
            var previous = find(user, c.requestId());
            if (previous != null) {
                if (previous.operation != Operation.CLEAR && !store.visible(previous)) throw RECORDS_CLEARED.failure();
                if (!digest.equals(previous.contentHash)) throw REQUEST_CONFLICT.failure();
                return receipt(previous, true, materials);
            }
            var epochs = store.epochs(user, c.trackId());
            if (c.accountEpoch() != epochs.accountEpoch() || c.trackEpoch() != null && c.trackEpoch() != epochs.trackEpoch())
                throw RECORDS_CLEARED.failure();

            // 清除版本已生效后，物理清理不阻止新版练习。新的清除仍按顺序执行。
            worker.drain(user, operation == Operation.CLEAR);
            if (!epochs.equals(store.epochs(user, c.trackId()))) throw RECORDS_CLEARED.failure();
            var old = store.mongo.findOne(query(where("userId").is(user).and("requestId").is(c.requestId())
                    .and("expiresAt").gt(new Date())), Attempt.class);
            if (old != null) {
                if (!store.visible(old)) throw RECORDS_CLEARED.failure();
                if (!digest.equals(old.contentHash)) throw REQUEST_CONFLICT.failure();
                return new Receipt(old.requestId, State.COMPLETED.name(), true, null, old.score,
                        StudyScoring.percent(old.score.numerator(), old.score.referenceLength()), null, null);
            }
            var r = new Request();
            r.userId = user;
            r.trackId = c.trackId();
            r.accountEpoch = epochs.accountEpoch();
            r.trackEpoch = epochs.trackEpoch();
            r.operation = operation;
            r.requestId = c.requestId();
            r.command = c;
            r.targetId = target;
            r.contentHash = digest;
            r.state = State.RECEIVED;
            if (operation == Operation.REMOVE) practice.validate(r);
            else if (operation != Operation.CLEAR) {
                var material = materials.require(c.trackId());
                material.check(c.revisionId(), c.cueIndex());
                switch (operation) {
                    case PROGRESS -> progress.validate(r, material.cues().size());
                    case ATTEMPT -> r.score = StudyScoring.verify(c, material.cues().get(c.cueIndex()), new Date());
                    case REVIEW -> practice.validate(r);
                    default -> throw INVALID_RANGE.failure();
                }
            }
            var filter = StudyStore.scope(user, null).and("lockOwner").is(token).and("lockUntil").gt(new Date())
                    .and("accountEpoch").is(epochs.accountEpoch());
            r.acceptedAt = r.score == null ? new Date() : r.score.submittedAt();
            var order = store.mongo.findAndModify(query(filter), new Update().inc("nextOrder", 1L),
                    FindAndModifyOptions.options().returnNew(true), Coverage.class);
            if (order == null) throw DEPENDENCY_UNAVAILABLE.failure();
            r.order = order.nextOrder;
            store.mongo.remove(query(where("userId").is(user).and("requestId").is(c.requestId())
                    .and("expiresAt").lte(new Date()).and("state").in(State.COMPLETED, State.REJECTED)), Request.class);
            store.mongo.insert(r);
            if (operation == Operation.CLEAR) erasure.audit(r, "ACCEPTED");
            worker.process(r);
            var result = find(user, r.requestId);
            if (result == null) throw DEPENDENCY_UNAVAILABLE.failure();
            if (result.error != null) throw result.error.failure();
            return receipt(result, false, materials);
        });
    }
}
