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

@Component
@StudyEnabled
final class StudyProgress {
    private final StudyStore store;
    private final StudyAccess access;

    StudyProgress(StudyStore store, StudyAccess access) {
        this.store = store;
        this.access = access;
    }

    record Snapshot(long accountEpoch, long trackEpoch, StudyAccess.Availability availability,
                    List<ProgressView> progress) {}

    Snapshot read(long user, long track) {
        if (track <= 0) throw INVALID_RANGE.failure();
        var status = access.batch(user, List.of(track)).status(track, null);
        var epochs = store.epochs(user, track);
        List<ProgressView> progress = List.of();
        if (status.available()) {
            Criteria filter = StudyStore.scope(user, track).and("revisionId").is(status.currentRevisionId())
                    .and("accountEpoch").is(epochs.accountEpoch()).and("trackEpoch").is(epochs.trackEpoch());
            progress = store.mongo.find(query(filter), Progress.class).stream().map(ProgressView::of).toList();
            if (!epochs.equals(store.epochs(user, track))) throw RECORDS_CLEARED.failure();
        }
        return new Snapshot(epochs.accountEpoch(), epochs.trackEpoch(), status, progress);
    }

    private Progress current(Request r, Mode mode) {
        var filter = StudyStore.active(r).and("revisionId").is(r.command.revisionId()).and("mode").is(mode);
        return store.mongo.findOne(query(filter), Progress.class);
    }

    void validate(Request r, int count) {
        var c = r.command;
        StudyRanges.check(c.startIndex(), c.endIndex(), count);
        if (c.version() == null || c.version() < 0 || c.mode() == null || c.status() == null
                || c.repeatCount() == null || c.repeatCount() != -1 && c.repeatCount() <= 0
                || c.intervalMs() == null || c.intervalMs() < 0
                || c.completedRepeats() != null && c.completedRepeats() < 0) throw INVALID_RANGE.failure();
        for (var range : ranges(c)) {
            if (range == null) throw INVALID_RANGE.failure();
            StudyRanges.check(range.startIndex(), range.endIndex(), count);
        }
        var p = current(r, c.mode());
        checkVersion(c, p);
        r.dailyRanges = StudyRanges.added(p == null ? List.of() : p.completedRanges, ranges(c));
        if (c.mode() == Mode.DICTATION || c.mode() == Mode.REVIEW) {
            // 听写和复习的完成依据仅来自有效听写。
            if (!r.dailyRanges.isEmpty()) throw INVALID_RANGE.failure();
            if (c.status() == Status.COMPLETED && (p == null || p.completedRanges.stream()
                    .noneMatch(range -> range.startIndex() <= c.cueIndex() && range.endIndex() >= c.cueIndex())))
                throw INVALID_RANGE.failure();
        }
        if (c.mode() == Mode.REPEAT) {
            boolean marked = Boolean.TRUE.equals(c.confirmed());
            long rounds = selectionRepeats(p, c);
            boolean completed = c.repeatCount() != -1 && rounds >= c.repeatCount();
            boolean alreadyDone = p != null && p.status == Status.COMPLETED
                    && p.startIndex == c.startIndex() && p.endIndex == c.endIndex() && p.repeatCount == c.repeatCount();
            if (r.dailyRanges.stream().anyMatch(range -> range.startIndex() < c.startIndex()
                    || range.endIndex() > c.endIndex())) throw INVALID_RANGE.failure();
            if ((!r.dailyRanges.isEmpty() || c.status() == Status.COMPLETED && !alreadyDone)
                    && !marked && !completed) throw INVALID_RANGE.failure();
            if (marked || completed && c.completedRepeats() != null && c.completedRepeats() > 0)
                r.dailyRanges = StudyRanges.union(r.dailyRanges, List.of(new Range(c.startIndex(), c.endIndex())));
        } else if (c.mode() == Mode.LISTENING && Boolean.TRUE.equals(c.confirmed())) {
            r.dailyRanges = StudyRanges.union(r.dailyRanges, List.of(new Range(c.cueIndex(), c.cueIndex())));
        }
    }

    private long selectionRepeats(Progress p, StudyCommand c) {
        boolean continuing = p != null && p.startIndex == c.startIndex() && p.endIndex == c.endIndex()
                && p.repeatCount == c.repeatCount() && p.status != Status.COMPLETED;
        return (continuing ? p.selectionRepeats : 0L) + Objects.requireNonNullElse(c.completedRepeats(), 0);
    }

    private void checkVersion(StudyCommand c, Progress p) {
        if (c.version() != (p == null ? 0L : p.version))
            throw StudyError.conflict(p == null ? null : ProgressView.of(p));
    }

    static List<Range> ranges(StudyCommand c) {
        return c.completedRanges() == null ? List.of() : c.completedRanges();
    }

    ProgressView apply(Request r) {
        StudyCommand c = r.command;
        boolean attempt = r.operation == Operation.ATTEMPT;
        Mode mode = attempt ? (c.mode() == Mode.REVIEW ? Mode.REVIEW : Mode.DICTATION) : c.mode();
        Progress p = current(r, mode);
        if (p != null && p.lastOrder == r.order) return ProgressView.of(p);
        if (p != null && p.lastOrder > r.order) throw REQUEST_CONFLICT.failure();
        if (!attempt) checkVersion(c, p);
        if (p == null) {
            p = new Progress();
            p.revisionId = c.revisionId();
            p.mode = mode;
            p.cueIndex = p.startIndex = p.endIndex = c.cueIndex();
            p.status = Status.IN_PROGRESS;
            p.repeatCount = 1;
        }
        if (attempt) {
            p.cueIndex = p.startIndex = p.endIndex = c.cueIndex();
            p.completedRanges = StudyRanges.union(p.completedRanges, List.of(new Range(c.cueIndex(), c.cueIndex())));
        } else {
            if (mode == Mode.REPEAT) p.selectionRepeats = selectionRepeats(p, c);
            p.cueIndex = c.cueIndex();
            p.startIndex = c.startIndex();
            p.endIndex = c.endIndex();
            p.intervalMs = c.intervalMs();
            p.repeatCount = c.repeatCount();
            p.status = c.status();
            p.completedRepeats += Objects.requireNonNullElse(c.completedRepeats(), 0);
            p.completedRanges = StudyRanges.union(p.completedRanges, r.dailyRanges);
        }
        p.version++;
        p.updatedAt = r.acceptedAt;
        store.apply(p, r);
        return ProgressView.of(p);
    }
}
