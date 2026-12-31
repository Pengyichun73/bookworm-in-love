package com.peng.tingshu.user.study;

import jakarta.annotation.PostConstruct;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.stereotype.Component;
import static org.springframework.data.domain.Sort.Direction.*;
import static com.peng.tingshu.user.study.StudyRecords.*;

@Component
@StudyEnabled
final class StudyIndexes {
    private final MongoTemplate mongo;

    StudyIndexes(MongoTemplate mongo) { this.mongo = mongo; }

    @PostConstruct
    void ensure() {
        unique(Progress.class, "userId", "trackId", "revisionId", "mode");
        unique(Attempt.class, "userId", "requestId");
        index(Attempt.class, new Index().on("userId", ASC).on("submittedAt", DESC).on("_id", DESC));
        unique(ReviewItem.class, "userId", "trackId", "revisionId", "cueIndex");
        index(ReviewItem.class, new Index().on("userId", ASC).on("updatedAt", DESC).on("_id", DESC));
        unique(CueSummary.class, "userId", "trackId", "revisionId", "cueIndex");
        unique(Coverage.class, "userId", "trackId");
        index(Coverage.class, fields("trackId", "_id"));
        unique(Request.class, "userId", "requestId");
        index(Request.class, fields("state", "leaseUntil", "acceptedAt"));
        index(Request.class, fields("userId", "state", "order"));
        unique(DailySummary.class, "userId", "date", "metricVersion");
        index(DailySummary.class, fields("changedAt").sparse());
        unique(DailyTrack.class, "userId", "date", "trackId", "metricVersion");

        for (var type : java.util.List.of(Progress.class, Attempt.class, ReviewItem.class,
                CueSummary.class, Request.class, DailyTrack.class)) {
            index(type, fields("userId", "trackId", "accountEpoch", "trackEpoch"));
        }
        // 仅终态请求写入 expiresAt。长期摘要、范围标记和进度不参与 TTL。
        for (var type : java.util.List.of(Attempt.class, Request.class, DailySummary.class, DailyTrack.class)) {
            index(type, new Index().on("expiresAt", ASC).expire(0));
        }
    }

    private Index fields(String... keys) {
        var index = new Index();
        for (String key : keys) index.on(key, ASC);
        return index;
    }

    private void unique(Class<?> type, String... keys) { index(type, fields(keys).unique()); }

    private void index(Class<?> type, Index index) { mongo.indexOps(type).ensureIndex(index); }
}
