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
import java.time.temporal.ChronoUnit;

@Component
@StudyEnabled
final class StudyPractice {
    private final StudyStore store;

    StudyPractice(StudyStore store) { this.store = store; }

    private ReviewItem item(Request r) {
        return store.mongo.findOne(query(StudyStore.cue(r)), ReviewItem.class);
    }

    ReviewItem removalTarget(Request r) {
        if (r.targetId == null || !ObjectId.isValid(r.targetId)) throw INVALID_RANGE.failure();
        return store.mongo.findOne(query(StudyStore.active(r).and("_id").is(new ObjectId(r.targetId))), ReviewItem.class);
    }

    void validate(Request r) {
        if (r.operation == Operation.REMOVE) {
            if (removalTarget(r) == null) throw RECORDS_CLEARED.failure();
        } else if (r.command.action() == null || r.command.action() != Action.FAVORITE && item(r) == null)
            throw INVALID_RANGE.failure();
    }

    void remove(Request r) {
        var item = removalTarget(r);
        if (item == null) return;
        var criteria = StudyStore.active(r).and("revisionId").is(item.revisionId).and("cueIndex").is(item.cueIndex);
        var summary = store.mongo.findOne(query(criteria), CueSummary.class);
        if (summary == null) {
            summary = new CueSummary();
            summary.revisionId = item.revisionId;
            summary.cueIndex = item.cueIndex;
        }
        if (summary.lastOrder < r.order) {
            summary.removedOrder = r.order;
            store.apply(summary, r);
        }
        store.requireOwner(r);
        store.mongo.remove(query(StudyStore.active(r).and("_id").is(item.id).and("lastOrder").lt(r.order)), ReviewItem.class);
    }

    void attempt(Request r) {
        var identity = where("userId").is(r.userId).and("requestId").is(r.requestId);
        Attempt attempt = store.mongo.findOne(query(identity), Attempt.class);
        if (attempt != null && !attempt.expiresAt.after(new Date()) && attempt.lastOrder != r.order) {
            store.requireOwner(r);
            store.mongo.remove(query(where("_id").is(attempt.id).and("userId").is(r.userId)
                    .and("expiresAt").lte(new Date())), Attempt.class);
            attempt = null;
        }
        if (attempt == null) {
            attempt = new Attempt();
            attempt.score = r.score;
            attempt.requestId = r.requestId;
            attempt.contentHash = r.contentHash;
            attempt.submittedAt = r.acceptedAt;
            attempt.expiresAt = Date.from(r.acceptedAt.toInstant().plus(365, ChronoUnit.DAYS));
            store.apply(attempt, r);
        } else if (!r.contentHash.equals(attempt.contentHash) || attempt.lastOrder != r.order) {
            throw REQUEST_CONFLICT.failure();
        }
        var summary = store.mongo.findOne(query(StudyStore.cue(r)), CueSummary.class);
        if (summary == null) summary = new CueSummary();
        if (summary.lastOrder > r.order || summary.removedOrder >= r.order) return;
        boolean missed = r.score.numerator() < r.score.referenceLength();
        if (summary.lastOrder < r.order) {
            Grades grades = r.score.answerRevealed() ? summary.revealed : summary.independent;
            if (grades.count++ == 0) grades.first = r.score;
            grades.latest = r.score;
            if (grades.best == null || (long) grades.best.numerator() * r.score.referenceLength()
                    < (long) r.score.numerator() * grades.best.referenceLength()) grades.best = r.score;
            if (missed) summary.streak = 0;
            else if (!r.score.answerRevealed()) summary.streak++;
            summary.lastPracticedAt = r.acceptedAt;
            store.apply(summary, r);
        }
        var review = item(r);
        if (review == null && !missed) return;
        if (review == null) review = new ReviewItem();
        if (review.lastOrder < r.order) {
            review.streak = summary.streak;
            if (missed) {
                review.automatic = true;
                review.errors++;
                review.mastery = Mastery.PENDING;
            } else if (!r.score.answerRevealed() && review.mastery != Mastery.MASTERED) {
                review.mastery = review.streak >= 2 ? Mastery.MASTERED : Mastery.REVIEWING;
            }
            review.updatedAt = r.acceptedAt;
            store.apply(review, r);
        }
        r.reviewId = review.id.toHexString();
    }

    void review(Request r) {
        var review = item(r);
        if (review == null) {
            if (r.command.action() != Action.FAVORITE) throw RECORDS_CLEARED.failure();
            review = new ReviewItem();
            review.mastery = Mastery.PENDING;
            var summary = store.mongo.findOne(query(StudyStore.cue(r)), CueSummary.class);
            if (summary != null) {
                if (summary.removedOrder >= r.order) throw RECORDS_CLEARED.failure();
                review.streak = summary.streak;
            }
        }
        if (review.lastOrder < r.order) {
            switch (r.command.action()) {
                case FAVORITE -> review.favorite = true;
                case MASTER -> review.mastery = Mastery.MASTERED;
                case REVIEW -> review.mastery = Mastery.REVIEWING;
            }
            review.updatedAt = r.acceptedAt;
            store.apply(review, r);
        }
        r.reviewId = review.id.toHexString();
    }
}
