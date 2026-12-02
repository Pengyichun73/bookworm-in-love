package com.peng.tingshu.common.trace;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.LoggerFactory;

import java.util.Map;

@Aspect
public class ScheduledTraceAspect {
    @Around("@annotation(org.springframework.scheduling.annotation.Scheduled)")
    public Object run(ProceedingJoinPoint invocation) throws Throwable {
        try (TraceContext.Scope ignored = TraceContext.open(Map.of("traceId", TraceContext.normalize(null), "event", "scheduled_task"))) {
            try {
                return invocation.proceed();
            } catch (Throwable failure) {
                LoggerFactory.getLogger("bookworm.scheduler").error("定时任务失败", failure);
                throw failure;
            }
        }
    }
}
