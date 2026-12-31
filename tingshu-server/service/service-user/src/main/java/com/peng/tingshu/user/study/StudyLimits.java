package com.peng.tingshu.user.study;

import java.util.*;
import org.springframework.stereotype.Component;
import static com.peng.tingshu.user.study.StudyCommand.*;
import static com.peng.tingshu.user.study.StudyRecords.*;
import static com.peng.tingshu.user.study.StudyError.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

@Component
@StudyEnabled
final class StudyLimits {
    private static final DefaultRedisScript<Long> INCREMENT = new DefaultRedisScript<>(
            "local n=redis.call('incr',KEYS[1]); if n==1 then redis.call('expire',KEYS[1],120) end; return n", Long.class);
    private final StringRedisTemplate redis;

    StudyLimits(StringRedisTemplate redis) { this.redis = redis; }

    void take(long user, String bucket, int limit) {
        String key = "study:rate:" + user + ":" + bucket + ":" + System.currentTimeMillis() / 60000;
        Long count = redis.execute(INCREMENT, List.of(key));
        if (count == null) throw DEPENDENCY_UNAVAILABLE.failure();
        if (count > limit) throw RATE_LIMITED.failure();
    }

    void write(long user, Operation operation) {
        switch (operation) {
            case PROGRESS -> take(user, "progress-write", 60);
            case REVIEW, REMOVE -> take(user, "review", 60);
            case ATTEMPT -> take(user, "attempt", 60);
            case CLEAR -> take(user, "erase", 3);
        }
    }
}
