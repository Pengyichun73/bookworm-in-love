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
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.scheduling.annotation.Scheduled;
import java.time.temporal.ChronoUnit;
import org.slf4j.LoggerFactory;

@Component
@StudyEnabled
class StudyWorker {
    private final StudyStore store;
    private final StudyLock lock;
    private final StudyProgress progress;
    private final StudyPractice practice;
    private final StudyDaily daily;
    private final StudyErasure erasure;
    private static final List<State> PENDING = List.of(State.RECEIVED, State.PROCESSING, State.RETRY_PENDING);

    StudyWorker(StudyStore store, StudyLock lock, StudyProgress progress, StudyPractice practice,
                StudyDaily daily, StudyErasure erasure) {
        this.store = store;
        this.lock = lock;
        this.progress = progress;
        this.practice = practice;
        this.daily = daily;
        this.erasure = erasure;
    }

    void drain(long user, boolean includeCleanup) {
        var criteria = where("userId").is(user).and("state").in(PENDING);
        if (!includeCleanup) criteria.and("cleanupPending").ne(true);
        var first = store.mongo.findOne(query(criteria).with(Sort.by("order")).limit(1), Request.class);
        if (first == null) return;
        if (!process(first)) throw DEPENDENCY_UNAVAILABLE.failure();
        if (store.mongo.exists(query(criteria), Request.class)) throw DEPENDENCY_UNAVAILABLE.failure();
    }

    boolean process(Request pending) {
        String owner = UUID.randomUUID().toString();
        var eligible = where("_id").is(pending.id).and("userId").is(pending.userId).and("command").ne(null)
                .orOperator(where("state").in(State.RECEIVED, State.RETRY_PENDING),
                        where("state").is(State.PROCESSING).and("leaseUntil").lte(new Date()));
        var claim = new Update().set("state", State.PROCESSING).set("owner", owner)
                .set("leaseUntil", new Date(System.currentTimeMillis() + 60000));
        var r = store.mongo.findAndModify(query(eligible), claim, FindAndModifyOptions.options().returnNew(true), Request.class);
        if (r == null) return false;
        try {
            if (r.operation != Operation.CLEAR) store.requireOwner(r);
            switch (r.operation) {
                case PROGRESS -> r.progress = progress.apply(r);
                case ATTEMPT -> {
                    practice.attempt(r);
                    r.progress = progress.apply(r);
                }
                case REVIEW -> practice.review(r);
                case REMOVE -> practice.remove(r);
                case CLEAR -> erasure.apply(r);
            }
            if (r.operation == Operation.ATTEMPT || r.operation == Operation.PROGRESS) daily.record(r);
            if (r.operation != Operation.CLEAR) store.requireOwner(r);
            return finish(r, null);
        } catch (Failure failure) {
            StudyError error = failure.detail.errorType();
            if (error.code < 500 && error != RATE_LIMITED) return finish(r, error);
        } catch (RuntimeException failure) {
            LoggerFactory.getLogger(StudyWorker.class).warn("精听受理等待恢复，异常类型 {}", failure.getClass().getSimpleName());
        }
        store.mongo.updateFirst(query(StudyStore.lease(r)), new Update().set("state", State.RETRY_PENDING)
                .unset("owner").unset("leaseUntil"), Request.class);
        return false;
    }

    private boolean finish(Request r, StudyError error) {
        Date now = new Date();
        var update = new Update().set("state", error == null ? State.COMPLETED : State.REJECTED)
                .set("finishedAt", now).set("expiresAt", Date.from(now.toInstant().plus(30, ChronoUnit.DAYS)))
                .unset("command").unset("dailyRanges").unset("owner").unset("leaseUntil").unset("cleanupPending");
        if (error == null) update.set("progress", r.progress).set("reviewId", r.reviewId);
        else update.set("error", error).unset("score");
        boolean done = store.mongo.updateFirst(query(StudyStore.lease(r)), update, Request.class).getMatchedCount() == 1;
        if (done && error == null && r.operation == Operation.CLEAR) erasure.audit(r, "COMPLETED");
        return done;
    }

    @Scheduled(initialDelay = 30000, fixedDelay = 60000)
    public void recover() {
        var eligible = new Criteria().orOperator(where("state").in(State.RECEIVED, State.RETRY_PENDING),
                where("state").is(State.PROCESSING).and("leaseUntil").lte(new Date()));
        var rows = store.mongo.find(query(eligible).with(Sort.by("acceptedAt")).limit(50), Request.class);
        for (var row : rows) {
            try { lock.run(row.userId, token -> { drain(row.userId, row.operation == Operation.CLEAR); return null; }); }
            catch (RuntimeException failure) {
                LoggerFactory.getLogger(StudyWorker.class).warn("精听恢复暂缓，异常类型 {}", failure.getClass().getSimpleName());
            }
        }
    }
}
