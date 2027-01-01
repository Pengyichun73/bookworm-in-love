package com.peng.tingshu.user.study;

import java.util.*;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import static com.peng.tingshu.user.study.StudyCommand.*;

final class StudyRecords {
    private StudyRecords() {}

    // 当前态使用业务唯一键，清除版本仅作为条件，不能扩展唯一键。
    static abstract class Owned {
        @Id ObjectId id;
        long userId;
        long accountEpoch;
    }

    static abstract class Track extends Owned {
        Long trackId;
        long trackEpoch;
        long lastOrder;
    }

    static abstract class Cue extends Track {
        long revisionId;
        int cueIndex;
    }

    @Document("study_progress")
    static final class Progress extends Track {
        long revisionId;
        Mode mode;
        int cueIndex, startIndex, endIndex, repeatCount, intervalMs;
        long completedRepeats, selectionRepeats, version;
        List<Range> completedRanges = List.of();
        Status status;
        Date updatedAt;
    }

    record Score(int scoringVersion, int referenceLength, int substitutions, int deletions, int insertions,
                 int correctCharacters, int numerator, boolean answerRevealed, Date submittedAt) {}

    @Document("study_attempt")
    static final class Attempt extends Cue {
        String requestId, contentHash;
        Date submittedAt, expiresAt;
        Score score;
    }

    enum Mastery { PENDING, REVIEWING, MASTERED }

    @Document("study_review_item")
    static final class ReviewItem extends Cue {
        boolean automatic, favorite;
        long errors, streak;
        Mastery mastery;
        Date updatedAt;
    }

    static final class Grades {
        Score first, latest, best;
        long count;
    }

    @Document("study_cue_summary")
    static final class CueSummary extends Cue {
        Grades independent = new Grades();
        Grades revealed = new Grades();
        long streak, removedOrder;
        Date lastPracticedAt;
    }

    @Document("study_coverage")
    static final class Coverage extends Owned {
        // 空 trackId 表示账号范围。账号版本变化后，旧的声音版本自然失效。
        Long trackId;
        long trackEpoch, nextOrder, lastClearOrder;
        String lockOwner;
        Date lockUntil;
        Date firstObservedAt, erasedBefore, listeningErasedBefore;
    }

    enum State { RECEIVED, PROCESSING, RETRY_PENDING, COMPLETED, REJECTED }

    @Document("study_request")
    static final class Request extends Track {
        String requestId, contentHash, targetId;
        Operation operation;
        StudyCommand command;
        List<Range> dailyRanges;
        Score score;
        State state;
        long order;
        Date acceptedAt, leaseUntil, finishedAt, expiresAt;
        String owner;
        boolean cleanupPending;
        StudyError error;
        ProgressView progress;
        String reviewId;
    }

    record ProgressView(long trackId, long revisionId, Mode mode, int cueIndex, int startIndex, int endIndex,
                        List<Range> completedRanges, int repeatCount, int intervalMs, long completedRepeats,
                        Status status, long version, Date updatedAt) {
        static ProgressView of(Progress p) {
            return new ProgressView(p.trackId, p.revisionId, p.mode, p.cueIndex, p.startIndex, p.endIndex,
                    p.completedRanges, p.repeatCount, p.intervalMs, p.completedRepeats, p.status, p.version, p.updatedAt);
        }
    }

    record Interval(long startMs, long endMs) {}

    static final class Totals {
        long attempts, numerator, denominator;
    }

    static final class Contributions {
        long completedRepeats;
        Totals independent = new Totals();
        Totals revealed = new Totals();
        Map<String, List<Range>> completed = new HashMap<>();
    }

    @Document("study_daily_track")
    static final class DailyTrack extends Track {
        String date;
        int metricVersion;
        Contributions practice = new Contributions();
        List<Interval> intervals = List.of();
        Date expiresAt;
        String timingStatus;
        long generation;
    }

    @Document("study_daily_summary")
    static final class DailySummary extends Owned {
        String date;
        int metricVersion;
        String dirtyVersion, timingStatus;
        Date changedAt, computedAt, expiresAt;
        Long eligibleWallMs;
        long completedRepeats, completedCues;
        Totals independent, revealed;
    }
}
