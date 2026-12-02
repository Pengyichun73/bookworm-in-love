package com.peng.tingshu.common.trace;

import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Signature;
import org.apache.ibatis.session.ResultHandler;
import org.apache.ibatis.session.RowBounds;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.env.Environment;

@Intercepts({
        @Signature(type = Executor.class, method = "update", args = {MappedStatement.class, Object.class}),
        @Signature(type = Executor.class, method = "query", args = {MappedStatement.class, Object.class, RowBounds.class, ResultHandler.class})
})
public class SlowSqlInterceptor implements Interceptor {
    private final long threshold;
    public SlowSqlInterceptor(Environment environment) {
        threshold = environment.getProperty("TRACE_SLOW_THRESHOLD_MS", Long.class, 1000L);
    }

    @Override
    public Object intercept(Invocation invocation) throws Throwable {
        long start = System.nanoTime();
        try {
            return invocation.proceed();
        } finally {
            long elapsed = (System.nanoTime() - start) / 1_000_000;
            if (elapsed >= threshold) {
                try (TraceContext.Scope ignored = TraceContext.open(TraceContext.snapshot())) {
                    MDC.put("event", "slow_mapper");
                    MDC.put("mapperId", ((MappedStatement) invocation.getArgs()[0]).getId());
                    MDC.put("durationMs", Long.toString(elapsed));
                    LoggerFactory.getLogger("bookworm.sql").warn("Mapper 调用超过耗时阈值，不记录 SQL 参数");
                }
            }
        }
    }
}
