package com.peng.tingshu.search.executor;

import com.peng.tingshu.common.constant.RedisConstant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * @author love_ovo
 * @ClassName ExpireThreadExecutor.java
 * @createTime 2025年07月11日 16:01:00
 */
public class ExpireThreadExecutor {

    Logger logger = LoggerFactory.getLogger(this.getClass());

    private StringRedisTemplate redisTemplate;
    private Long taskId;
    static ScheduledExecutorService scheduledExecutorService = Executors.newScheduledThreadPool(2);
    static ScheduledFuture<?> scheduledFuture;

    public ExpireThreadExecutor(StringRedisTemplate redisTemplate, Long taskId) {
        this.redisTemplate = redisTemplate;
        this.taskId = taskId;
    }

    /**
     * 定义一个续期方法
     * @param ttl 锁的过期时间（单位由timeUnit决定）
     * @param timeUnit 时间单位（秒/毫秒等）
     *
     * 功能：启动一个定时任务，定期对Redis中的锁key进行续期
     * 实现原理：
     * 1. 使用ScheduledExecutorService创建一个定时任务
     * 2. 任务执行频率 = 锁过期时间的1/3（例如锁30秒过期，则每10秒续期一次）
     * 3. 每次续期都将锁的过期时间重置为原始ttl值
     *
     * 示例：如果ttl=30秒，则每10秒执行一次续期操作
     */
    public void renewal(Long ttl, TimeUnit timeUnit){
        scheduledFuture = scheduledExecutorService.scheduleAtFixedRate(com.peng.tingshu.common.trace.TraceContext.wrap(new Runnable() {
            @Override
            public void run() {
                logger.info("续费线程开始续期");
                // 续费操作，将锁key的过期时间重置为ttl
                redisTemplate.expire(RedisConstant.ALBUM_LOCK_SUFFIX + taskId, ttl, timeUnit);
            }
        }),ttl / 3, ttl / 3, TimeUnit.SECONDS);
    }

    /**
     * 中断续期任务方法
     * @return 返回是否成功取消续期任务
     *
     * 功能：取消正在进行的锁续期定时任务
     * 实现原理：
     * 1. 调用ScheduledFuture的cancel方法中断任务
     * 2. 参数true表示允许中断正在执行的任务
     * 3. 通常会在锁释放时调用此方法
     */
    public Boolean cancelRenewal(){
        boolean cancel = scheduledFuture.cancel(true); // 取消给线程池的任务
        logger.info("续费线程结束续期");
        return cancel;
    }

}
