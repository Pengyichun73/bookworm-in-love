package com.peng.tingshu.search.factory;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;


public class ScheduleTaskThreadPoolFactory {

    static ScheduledExecutorService scheduledExecutorService = null;


    // 加载ScheduleTaskThreadPoolFactory类的时候 提前将定时任务的线程池对象创建出来
    static {scheduledExecutorService = Executors.newScheduledThreadPool(2);}

    /**
     * 定义实例对象出来（单例设计模式） 饿汉式
     */
    private static ScheduleTaskThreadPoolFactory INSTANCE = new ScheduleTaskThreadPoolFactory();

    private ScheduleTaskThreadPoolFactory() {}

    /**
     * 提供一个方法 获取实例对象
     */
    public static ScheduleTaskThreadPoolFactory getINSTANCE() {
        return INSTANCE;
    }

    /**
     * 提供一个方法  接外部提交的任务
     */
    /**
     * 执行定时任务
     * @param runnable 要执行的任务
     * @param ttl 延迟时间数值
     * @param timeUnit 延迟时间单位
     */
    public void execute(Runnable runnable, Long ttl, TimeUnit timeUnit) {
        //执行延时任务
        scheduledExecutorService.schedule(com.peng.tingshu.common.trace.TraceContext.wrap(runnable), ttl, timeUnit);
    }

    /**
     * 计算当前时间与7天后凌晨2点的时间差(毫秒)
     * @param currentTime 当前时间戳(毫秒)
     * @return 时间差的绝对值(毫秒)
     */
    public Long diffTime(Long currentTime) {
        // 获取7天后的日期
        LocalDate localDate = LocalDate.now().plusDays(7);

        // 构造7天后凌晨2点的时间对象
        LocalDateTime localDateTime = LocalDateTime.of(localDate, LocalTime.of(2, 0, 0));

        // 转换为时间戳(毫秒)
        long time = localDateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();

        // 计算时间差
        Long diffTime = currentTime - time;

        // 返回时间差的绝对值
        long absDiffTime = Math.abs(diffTime);

        return absDiffTime;
    }
}
