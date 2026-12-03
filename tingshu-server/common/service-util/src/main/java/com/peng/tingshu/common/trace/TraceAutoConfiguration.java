package com.peng.tingshu.common.trace;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;

@AutoConfiguration
@Import({AuditLogWriter.class, AuditLogAspect.class, SlowSqlInterceptor.class, ScheduledTraceAspect.class})
public class TraceAutoConfiguration {
    @org.springframework.context.annotation.Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @Import(TraceResponseAdvice.class)
    public static class ServletConfiguration {
        @Bean
        public FilterRegistrationBean<TraceFilter> traceFilter(Environment environment) {
            FilterRegistrationBean<TraceFilter> registration = new FilterRegistrationBean<>(
                    new TraceFilter(Math.max(1L, environment.getProperty("TRACE_SLOW_THRESHOLD_MS", Long.class, 1000L))));
            registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
            return registration;
        }
    }
}
