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
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.dao.DuplicateKeyException;

@Component
@StudyEnabled
final class StudyStore {
    final MongoTemplate mongo;

    StudyStore(MongoTemplate mongo) { this.mongo = mongo; }

    record Epochs(long accountEpoch, long trackEpoch, long cutoff) {
        boolean includes(Track row) {
            return row.accountEpoch == accountEpoch && row.trackEpoch == trackEpoch;
        }
    }

    static Criteria scope(long user, Long track) {
        return where("userId").is(user).and("trackId").is(track);
    }

    Coverage coverage(long user, Long track) {
        return mongo.findOne(query(scope(user, track)), Coverage.class);
    }

    Epochs epochs(long user, Long track) {
        var account = coverage(user, null);
        long epoch = account == null ? 0 : account.accountEpoch;
        var item = track == null ? null : coverage(user, track);
        if (item != null && item.accountEpoch != epoch) item = null;
        return new Epochs(epoch, item == null ? 0 : item.trackEpoch,
                Math.max(cutoff(account), cutoff(item)));
    }

    private long cutoff(Coverage row) {
        return row == null || row.erasedBefore == null ? 0 : row.erasedBefore.getTime();
    }

    boolean visible(Track row) { return epochs(row.userId, row.trackId).includes(row); }

    static Criteria active(Track row) {
        return scope(row.userId, row.trackId).and("accountEpoch").is(row.accountEpoch)
                .and("trackEpoch").is(row.trackEpoch);
    }

    static Criteria cue(Request r) {
        return active(r).and("revisionId").is(r.command.revisionId()).and("cueIndex").is(r.command.cueIndex());
    }

    static void identify(Track row, Request r) {
        row.userId = r.userId;
        row.trackId = r.trackId;
        row.accountEpoch = r.accountEpoch;
        row.trackEpoch = r.trackEpoch;
        if (row instanceof Cue cue && r.operation != Operation.REMOVE) {
            cue.cueIndex = r.command.cueIndex();
            cue.revisionId = r.command.revisionId();
        }
    }

    // 更新只替换本次读到的版本。首次插入冲突交给请求恢复，禁止无条件 save。
    void apply(Track row, Request r) {
        requireOwner(r);
        long previous = row.lastOrder;
        row.lastOrder = r.order;
        if (row.id == null) {
            identify(row, r);
            row.id = new ObjectId();
            try {
                mongo.insert(row);
            } catch (DuplicateKeyException duplicate) {
                requireOwner(r);
                if (!removeObsolete(row)) throw duplicate;
                requireOwner(r);
                mongo.insert(row);
            }
        } else {
            var filter = active(row).and("_id").is(row.id).and("lastOrder").is(previous);
            if (row instanceof DailyTrack daily) filter.and("generation").is(daily.generation);
            replace(row, filter);
        }
        if (!visible(r)) {
            mongo.remove(query(active(row).and("_id").is(row.id)), row.getClass());
            throw RECORDS_CLEARED.failure();
        }
    }

    // 新版本首次插入与分批清理并发时，仅回收同一业务键下的旧版本。
    private boolean removeObsolete(Track row) {
        Criteria key = scope(row.userId, row.trackId);
        if (row instanceof Attempt attempt) {
            key.and("requestId").is(attempt.requestId);
        } else if (row instanceof Cue cue) {
            key.and("revisionId").is(cue.revisionId).and("cueIndex").is(cue.cueIndex);
        } else if (row instanceof Progress p) {
            key.and("revisionId").is(p.revisionId).and("mode").is(p.mode);
        } else if (row instanceof DailyTrack d) {
            key.and("date").is(d.date).and("metricVersion").is(d.metricVersion);
        } else return false;
        key.orOperator(where("accountEpoch").lt(row.accountEpoch),
                where("accountEpoch").is(row.accountEpoch).and("trackEpoch").lt(row.trackEpoch));
        return mongo.remove(query(key), row.getClass()).getDeletedCount() > 0;
    }

    void replace(Owned row, Criteria filter) {
        var document = new Document();
        mongo.getConverter().write(row, document);
        var collection = mongo.getCollection(mongo.getCollectionName(row.getClass()));
        if (collection.replaceOne(filter.getCriteriaObject(), document).getMatchedCount() != 1)
            throw DEPENDENCY_UNAVAILABLE.failure();
    }

    static Criteria lease(Request r) {
        return where("_id").is(r.id).and("userId").is(r.userId).and("owner").is(r.owner)
                .and("state").is(State.PROCESSING).and("leaseUntil").gt(new Date());
    }

    void requireOwner(Request r) {
        if (!mongo.exists(query(lease(r)), Request.class)) throw DEPENDENCY_UNAVAILABLE.failure();
        if (!visible(r)) throw RECORDS_CLEARED.failure();
    }
}
