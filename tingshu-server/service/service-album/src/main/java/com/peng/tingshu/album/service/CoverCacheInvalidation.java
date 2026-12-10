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

    public void album(long id) { afterSave("media:cover:album:" + id,
            com.peng.tingshu.common.constant.RedisConstant.ALBUM_INFO_PREFIX + id,
            com.peng.tingshu.common.constant.RedisConstant.CACHE_INFO_PREFIX + id); }
    public void track(long id) { afterSave("media:cover:track:" + id); }

    private void afterSave(String... keys) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() { evict(keys); }
            });
        } else {
            evict(keys);
        }
    }

    private void evict(String... keys) {
        try {
            var scriptKeys = new java.util.ArrayList<String>();
            scriptKeys.add("media:cover:revision");
            scriptKeys.addAll(java.util.List.of(keys));
            redis.execute(INVALIDATE, scriptKeys);
        } catch (DataAccessException failure) {
            log.warn("封面缓存失效失败 keys={}", java.util.Arrays.toString(keys), failure);
        }
    }

    private static final org.springframework.data.redis.core.script.DefaultRedisScript<Long> INVALIDATE =
            new org.springframework.data.redis.core.script.DefaultRedisScript<>(
                    "redis.call('incr',KEYS[1]); local count=0; for index=2,#KEYS do count=count+redis.call('del',KEYS[index]); end; return count", Long.class);
}
