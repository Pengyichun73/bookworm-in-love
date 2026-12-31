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
import java.util.function.Function;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.dao.DuplicateKeyException;

@Component
@StudyEnabled
final class StudyLock {
    private final MongoTemplate mongo;

    StudyLock(MongoTemplate mongo) { this.mongo = mongo; }

    // 声音清除会改变账号日统计。相同账号串行推进，文档本身仍需版本校验。
    <T> T run(long user, Function<String, T> task) {
        String owner = UUID.randomUUID().toString();
        var filter = StudyStore.scope(user, null).orOperator(where("lockUntil").exists(false),
                where("lockUntil").lte(new Date()));
        var update = new Update().set("lockOwner", owner).set("lockUntil", new Date(System.currentTimeMillis() + 60000))
                .setOnInsert("accountEpoch", 0L).setOnInsert("nextOrder", 0L);
        try {
            mongo.findAndModify(query(filter), update, FindAndModifyOptions.options().upsert(true).returnNew(true), Coverage.class);
        } catch (DuplicateKeyException busy) {
            throw DEPENDENCY_UNAVAILABLE.failure();
        }
        try {
            return task.apply(owner);
        } finally {
            mongo.updateFirst(query(StudyStore.scope(user, null).and("lockOwner").is(owner)),
                    new Update().unset("lockOwner").unset("lockUntil"), Coverage.class);
        }
    }
}
