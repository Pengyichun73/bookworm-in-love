package com.peng.tingshu.common.trace;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Map;

public class TraceFilter extends OncePerRequestFilter {
    private final long slowThreshold;

    public TraceFilter(long slowThreshold) { this.slowThreshold = slowThreshold; }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String traceId = TraceContext.normalize(request.getHeader(TraceContext.HEADER));
        long start = System.nanoTime();
        request.setAttribute(TraceContext.ATTRIBUTE, traceId);
        response.setHeader(TraceContext.HEADER, traceId);
        boolean failed = false;
        try (TraceContext.Scope ignored = TraceContext.open(Map.of("traceId", traceId,
                "requestUri", TraceContext.safePath(request.getRequestURI()), "method", request.getMethod(),
                "clientIp", request.getRemoteAddr()))) {
            try {
                chain.doFilter(request, response);
            } catch (IOException | ServletException | RuntimeException failure) {
                failed = true;
                throw failure;
            } finally {
                long elapsed = (System.nanoTime() - start) / 1_000_000;
                MDC.put("durationMs", Long.toString(elapsed));
                MDC.put("httpStatus", Integer.toString(failed ? 500 : response.getStatus()));
                Object code = request.getAttribute("trace.businessCode");
                if (code != null) MDC.put("businessCode", code.toString());
                MDC.put("event", "http_access");
                Object actor = request.getAttribute("trace.userId");
                if (actor != null) MDC.put("userId", actor.toString());
                if (!excluded(request.getRequestURI())) {
                    var logger = LoggerFactory.getLogger("bookworm.access");
                    if (failed || response.getStatus() >= 400 || (code != null && !"200".equals(code.toString())) || elapsed >= slowThreshold)
                        logger.warn("请求异常或超过耗时阈值");
                    else logger.info("请求完成");
                }
            }
        }
    }

    public static boolean excluded(String path) {
        return path.equals("/error") || path.equals("/health") || path.equals("/ready")
                || path.startsWith("/actuator/") || path.startsWith("/nacos/");
    }
}
