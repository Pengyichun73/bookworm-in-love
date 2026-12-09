package com.peng.tingshu.album.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@Slf4j
@RequiredArgsConstructor
public class CoverCacheInvalidation {
    private final StringRedisTemplate redis;

    public void album(long id) { afterSave("media:cover:album:" + id); }
    public void track(long id) { afterSave("media:cover:track:" + id); }

    private void afterSave(String key) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() { evict(key); }
            });
        } else {
            evict(key);
        }
    }

    private void evict(String key) {
        try {
            redis.execute(INVALIDATE, java.util.List.of("media:cover:revision", key));
        } catch (DataAccessException failure) {
            log.warn("封面缓存失效失败 key={}", key, failure);
        }
    }

    private static final org.springframework.data.redis.core.script.DefaultRedisScript<Long> INVALIDATE =
            new org.springframework.data.redis.core.script.DefaultRedisScript<>(
                    "redis.call('incr',KEYS[1]); return redis.call('del',KEYS[2])", Long.class);
}
