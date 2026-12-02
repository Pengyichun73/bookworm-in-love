package org.peng.cache.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * @author love_ovo
 * @ClassName Cacheable.java
 * @createTime 2025年07月14日 16:00:00
 */
@Target({ElementType.METHOD})  // 表示该注解只能用于方法上
@Retention(RetentionPolicy.RUNTIME)  // 表示该注解在运行时保留，可以通过反射获取
public @interface PengCacheable {
    /**
     * 缓存键，支持SpEL表达式
     * 默认值为空字符串
     */
    String cacheKey() default "";

    /**
     * 分布式锁的键，支持SpEL表达式
     * 必须指定，无默认值
     */
    String lockKey();

    /**
     * 布隆过滤器的键，支持SpEL表达式
     * 必须指定，无默认值
     */
    String bloomKey();

    /**
     * 是否启用布隆过滤器
     * 默认不启用(false)
     */
    boolean enableBloomFilter() default false;

    /**
     * 是否启用分布式锁
     * 默认不启用(false)
     */
    boolean enableLock() default false;

}
