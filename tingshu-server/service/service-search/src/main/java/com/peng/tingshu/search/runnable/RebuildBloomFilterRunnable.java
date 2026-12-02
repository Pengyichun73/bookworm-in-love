package com.peng.tingshu.search.runnable;

import com.peng.tingshu.search.factory.ScheduleTaskThreadPoolFactory;
import com.peng.tingshu.search.service.impl.ItemServiceImpl;
import org.redisson.api.RBloomFilter;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class RebuildBloomFilterRunnable implements Runnable {

    Logger logger = LoggerFactory.getLogger(this.getClass());

    private RedissonClient redissonClient;

    private StringRedisTemplate redisTemplate;

    private ItemServiceImpl itemServiceImpl;

    public RebuildBloomFilterRunnable(RedissonClient redissonClient, StringRedisTemplate redisTemplate, ItemServiceImpl itemServiceImpl) {
        this.redissonClient = redissonClient;
        this.redisTemplate = redisTemplate;
        this.itemServiceImpl = itemServiceImpl;
    }

    //优化做法：
    // 1.创建新布隆
    //2.初始化新布隆
    //3.将数据放到新布隆
    //4.删除老布隆的数据
    //5.删除老布隆的配置
    //6.将新布隆两个名字rename为老布隆

    @Override
    public void run() {
        try {
            // 1. 创建并初始化新布隆过滤器
            RBloomFilter<Object> newFilter = redissonClient.getBloomFilter("albumIdBloomFilterNew");
            newFilter.tryInit(5000000L, 0.000001);

            // 2. 加锁获取数据（示例）
            // 获取分布式锁，防止多节点同时重建布隆过滤器
            RLock lock = redissonClient.getLock("bloom_rebuild_lock");
            try {
                // 加锁（默认30秒超时，但会通过看门狗机制自动续期）
                lock.lock();
                List<Long> ids = itemServiceImpl.getAlbumInfoIdList();
                ids.forEach(newFilter::add);
            } finally {
                lock.unlock();
            }

            // 3.原子切换
            String script = "redis.call('del', KEYS[1]) " +
                    "redis.call('del', KEYS[2]) " +
                    "redis.call('rename', KEYS[3], KEYS[1]) " +
                    "redis.call('rename', KEYS[4], KEYS[2]) " +
                    "return 0";
            redisTemplate.execute(
                    new DefaultRedisScript<>(script, Long.class),
                    Arrays.asList(
                            "albumIdBloomFilter",
                            "{albumIdBloomFilter}:config",
                            "albumIdBloomFilterNew",
                            "{albumIdBloomFilterNew}:config"
                    )
            );
        } catch (Exception e) {
            logger.error("布隆过滤器重建失败", e);
        } finally {
            // 5. 确保下次调度
            ScheduleTaskThreadPoolFactory.getINSTANCE()
                    .execute(this, 7L, TimeUnit.DAYS);
        }
    }
}
