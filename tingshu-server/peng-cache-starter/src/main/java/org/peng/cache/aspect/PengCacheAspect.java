package org.peng.cache.aspect;

import com.fasterxml.jackson.core.type.TypeReference;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.peng.cache.annotation.PengCacheable;
import org.peng.cache.constant.CacheAbleConstant;
import org.peng.cache.service.CacheOpsService;
import org.redisson.api.RBloomFilter;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.expression.Expression;
import org.springframework.expression.common.TemplateParserContext;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;
import org.springframework.stereotype.Component;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.lang.reflect.Type;

/**
 * @author love_ovo
 * @ClassName CacheAspect.java
 * @createTime 2025年07月14日 16:00:00
 */
@Aspect
//@Component
public class PengCacheAspect {
    @Autowired
    private CacheOpsService cacheOpsService;
    @Autowired
    private RedissonClient redissonClient;
    @Autowired
    private RBloomFilter rBloomFilter;
    /**
     * 获取注解类
     * @param pjp
     * @param tClass
     * @param <T>
     * @return
     */
    private static <T extends Annotation> T getMethodAnnotation(ProceedingJoinPoint pjp, Class<T> tClass) {
        MethodSignature methodSignature = (MethodSignature) pjp.getSignature();
        Method method = methodSignature.getMethod();
        T annotation = (T) method.getAnnotation(tClass);
        return annotation;
    }
    /**
     * 获取方法的泛型返回值类型  public String getName()
     * @param pjp
     * @return
     */
    private static Type getMethodGerenicReturnType(ProceedingJoinPoint pjp) {
        MethodSignature methodSignature = (MethodSignature) pjp.getSignature();
        Method method = methodSignature.getMethod();
        Type genericReturnType = method.getGenericReturnType();
        return genericReturnType;
    }
    /**
     * 根据EL表达式获取key
     * @param cacheKeyExpression 获取到的EL表达式
     * @param pjp                切入点对象
     * @param resultClass        要获取的类型
     * @return
     *
     * 注解样例：
     * @Cacheable(
     *       cacheKey = RedisConstant.CACHE_INFO_PREFIX + "#{#args[0]}",
     *       lockKey = RedisConstant.ALBUM_LOCK_SUFFIX+"#{#args[0]}",
     *       bloomKey = "#{#args[0]}",
     *       enableBloomFilter = true,
     *       enableLock = true
     *       )
     */
    private <T> T dynamicComputeKey(String cacheKeyExpression, ProceedingJoinPoint pjp, Class<T> resultClass) {

        // 1.创建表达式解析器对象
        SpelExpressionParser spelExpressionParser = new SpelExpressionParser();

        // 2.创建计算上下文对象
        StandardEvaluationContext standardEvaluationContext = new StandardEvaluationContext();
        standardEvaluationContext.setVariable("args", pjp.getArgs());

        // 3.创建解析模版对象
        TemplateParserContext templateParserContext = new TemplateParserContext();

        // 4.解析表达式
        Expression expression = spelExpressionParser.parseExpression(cacheKeyExpression, templateParserContext);

        // 5.获取计算之后的值
        T value = expression.getValue(standardEvaluationContext, resultClass);

        // 6.缓存key的值返回
        return value;
    }

    @Around(value = "@annotation(org.peng.cache.annotation.PengCacheable)")
    public Object cacheCheck(ProceedingJoinPoint pjp) throws Throwable {
        // 1.获取目标方法的指定注解对象
        PengCacheable pengCacheable = getMethodAnnotation(pjp, PengCacheable.class);

        // 2.获取目标方法泛型或非泛型的返回值类型
        Type genericReturnType = getMethodGerenicReturnType(pjp);

        // 3.定义变量
        // 3.1 定义缓存key表达式
        String cacheKeyExpression = pengCacheable.cacheKey();
        // 3.2  计算缓存key
        String cacheKey = dynamicComputeKey(cacheKeyExpression, pjp, String.class);

        // 3.3 定义锁key表达式
        String lockKeyExpression = pengCacheable.lockKey();
        // 3.4 计算锁的key
        String lockKey = dynamicComputeKey(lockKeyExpression, pjp, String.class);

        // 3.5 定义布隆过滤器的key表达式
        String bloomKeyExpression = pengCacheable.bloomKey();
        // 3.6 计算布隆过滤器的key
        Long bloomKey = dynamicComputeKey(bloomKeyExpression, pjp, Long.class);

        // 3.7 获取分布式布隆过滤器的开关
        boolean enableBloomFilter = pengCacheable.enableBloomFilter();
        // 3.8 获取分布式锁的开关
        boolean enableLockFlag = pengCacheable.enableLock();

        // 4.使用布隆过滤器
        if (enableBloomFilter) {
            if (!rBloomFilter.contains(bloomKey)) {
                return null;
            }
        }

        // 5.直接查询缓存
        Object dataFromCache = cacheOpsService.getDataFromCache(cacheKey, new TypeReference<Object>() {
            @Override
            public Type getType() {
                return genericReturnType;
            }
        });

        // 6.缓存命中
        if (dataFromCache != null) {
            return dataFromCache;
        }

        // 7.缓存未命中且没有开启分布式锁，直接恢复被拦截的方法
        if (!enableLockFlag) {
            // 7.1.回源
            Object proceed = pjp.proceed(); // 执行被拦截的原始目标方法
            // 7.2 同步数据到缓存中
            cacheOpsService.saveDataToCache(cacheKey, proceed);
            // 7.3 返回数据
            return proceed;
        }

        // 8.开启分布式锁 获取锁对象
        RLock lock = redissonClient.getLock(lockKey);
        // 9.抢锁
        boolean acquireLock = lock.tryLock();
        // 10.抢锁成功
        // 拿到锁 -> 当前线程负责回源 + 写缓存
        if (acquireLock) {
            try {
                // 11.回源
                Object proceed = pjp.proceed(); // 执行目标方法

                // 12.同步数据到缓存中
                cacheOpsService.saveDataToCache(cacheKey, proceed);

                // 13.返回数据
                return proceed;
            } finally {
                lock.unlock();// 释放锁
            }
        } else {
            // 14.抢锁失败
            // 没拿到锁 -> 说明已经有人在处理了
            // 这里 sleep 一会儿，给持锁线程时间写缓存
            // 再查缓存，如果还是没数据 -> 兜底回源
            Thread.sleep(CacheAbleConstant.DATA_SYNC_TTL); // 压测给一个精准值

            // 15.查询缓存
            Object result = cacheOpsService.getDataFromCache(cacheKey, new TypeReference<Object>() {
                @Override
                public Type getType() {
                    return genericReturnType;
                }
            });
            // 16. 缓存命中
            if (result != null) {
                return result;
            }
            // 17. 兜底继续回源
            return pjp.proceed(); // 执行目标方法
        }
    }
}
