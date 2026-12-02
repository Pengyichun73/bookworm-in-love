package org.peng.cache.configuration;

import org.peng.cache.aspect.PengCacheAspect;
import org.peng.cache.constant.CacheAbleConstant;
import org.peng.cache.service.impl.CacheOpsServiceImpl;
import org.redisson.Redisson;
import org.redisson.api.RBloomFilter;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.data.redis.RedisProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * @author love_ovo
 * @ClassName RedissionConfiguration.java
 * @createTime 2025年07月12日 18:48:00
 */
@Configuration
public class CacheAbleAutoConfiguration {
    @Autowired
    private StringRedisTemplate redisTemplate;
    @Autowired
    private RedisProperties redisProperties;

    Logger logger = LoggerFactory.getLogger(this.getClass());

    // 初始化RedissonClient
    @Bean
    public RedissonClient redissonClient() {

        Config config = new Config();
        // 提供Redis的url地址以及密码
        config.useSingleServer()
                .setAddress(CacheAbleConstant.CACHE_REDIS_PROTOCOL + redisProperties.getHost() + CacheAbleConstant.CACHE_REDIS_PORT_SPLIT + redisProperties.getPort())
                .setPassword(redisProperties.getPassword());
        RedissonClient redissonClient = Redisson.create(config);

        return redissonClient;
    }

    @Bean
    public RBloomFilter rBloomFilter(RedissonClient redissonClient) {
        // 1.得到布隆过滤器对象
        RBloomFilter<Object> albumIdBloomFilter = redissonClient.getBloomFilter(CacheAbleConstant.DISTRO_BLOOM_FILTER_NAME);
        String bloomFilterLockKey = CacheAbleConstant.DISTRO_BLOOM_FILTER_LOCK_KEY;
        // 利用分布式锁保证分布式布隆的初始化只做一次
        Boolean aBoolean = redisTemplate.opsForValue().setIfAbsent(bloomFilterLockKey, CacheAbleConstant.DISTRO_BLOOM_FILTER_LOCK_VALUE);
        if (aBoolean) {
            // 2.初始化布隆过滤器
            boolean b = albumIdBloomFilter.tryInit(CacheAbleConstant.DISTRO_BLOOM_FILTER_EXCEPTED_INSERT, CacheAbleConstant.DISTRO_BLOOM_FILTER_FPP);
            if (b) {
                logger.info("分布式布隆过滤器初始化完，但是数据还未同步进去");
            } else {
                logger.info("分布式布隆过滤器已经初始化完毕");
            }
        }
        return albumIdBloomFilter;
    }

    /**
     * 定义缓存切面类组件(切面逻辑起作用)
     */
    @Bean
    public PengCacheAspect PengCacheAspect() {
        return new PengCacheAspect();
    }

    /**
     * 定义操作缓存的业务组件（用缓存组件操作缓存）
     */
    @Bean
    public CacheOpsServiceImpl CacheOpsService() {
        return new CacheOpsServiceImpl();
    }
}
