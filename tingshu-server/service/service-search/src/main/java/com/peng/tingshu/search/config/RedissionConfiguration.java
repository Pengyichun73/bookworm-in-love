package com.peng.tingshu.search.config;

import org.redisson.Redisson;
import org.redisson.api.RBloomFilter;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.data.redis.RedisProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * @author love_ovo
 * @ClassName RedissionConfiguration.java
 * @createTime 2025年07月12日 18:48:00
 */
//@Configuration 后续启动peng-cache-starter模块进行缓存的统一管理
public class RedissionConfiguration {
    @Autowired
    private RedisProperties redisProperties;

    // 初始化RedissonClient
    @Bean
    public RedissonClient redissonClient() {

        Config config = new Config();
        // 提供Redis的url地址以及密码
        config.useSingleServer()
                .setAddress("redis://"+redisProperties.getHost()+":"+redisProperties.getPort())
                .setPassword(redisProperties.getPassword());
        RedissonClient redisson = Redisson.create(config);

        return redisson;
    }

    @Bean
    public RBloomFilter<Long> rBloomFilter(RedissonClient redissonClient) {
        // 1.得到布隆过滤器对象
        RBloomFilter<Long> bloomFilter = redissonClient.getBloomFilter("albumIdBloomFilter");

        // 2. 初始化布隆
        bloomFilter.tryInit(5000000L, 0.000001);

        // bloomFilter.count();//布隆中到底放了多少个元素
        return bloomFilter;
    }
}
