package com.peng.tingshu.gateway.filter;

import com.peng.tingshu.common.trace.TraceContext;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.Map;

@Component
public class TraceGlobalFilter implements GlobalFilter, org.springframework.web.server.WebFilter, Ordered {
    @Value("${TRACE_SLOW_THRESHOLD_MS:1000}")
    private long slowThreshold;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        if (exchange.getAttribute(TraceContext.ATTRIBUTE) != null) return chain.filter(exchange);
        return traced(exchange, chain::filter);
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, org.springframework.web.server.WebFilterChain chain) {
        return traced(exchange, chain::filter);
    }

    private Mono<Void> traced(ServerWebExchange exchange, java.util.function.Function<ServerWebExchange, Mono<Void>> chain) {
        return Mono.defer(() -> {
            String traceId = TraceContext.normalize(exchange.getRequest().getHeaders().getFirst(TraceContext.HEADER));
            exchange.getAttributes().put(TraceContext.ATTRIBUTE, traceId);
            long start = System.nanoTime();
            exchange.getResponse().beforeCommit(() -> {
                exchange.getResponse().getHeaders().set(TraceContext.HEADER, traceId);
                return Mono.empty();
            });
            ServerWebExchange traced = exchange.mutate().request(exchange.getRequest().mutate()
                    .headers(headers -> headers.set(TraceContext.HEADER, traceId)).build()).build();
            return chain.apply(traced).doOnError(failure -> exchange.getAttributes().put("trace.failed", true))
                    .doFinally(signal -> {
                        String path = exchange.getRequest().getURI().getPath();
                        if (path.startsWith("/actuator/") || path.equals("/error") || path.equals("/health") || path.equals("/ready")) return;
                        long elapsed = (System.nanoTime() - start) / 1_000_000;
                        boolean failed = Boolean.TRUE.equals(exchange.getAttribute("trace.failed"));
                        int status = exchange.getResponse().getStatusCode() == null ? (failed ? 500 : 200)
                                : exchange.getResponse().getStatusCode().value();
                        String clientIp = exchange.getRequest().getRemoteAddress() == null ? ""
                                : exchange.getRequest().getRemoteAddress().getAddress().getHostAddress();
                        Map<String, String> context = Map.of("traceId", traceId, "requestUri", TraceContext.safePath(path),
                                "method", exchange.getRequest().getMethod().name(), "clientIp", clientIp,
                                "httpStatus", Integer.toString(status), "durationMs", Long.toString(elapsed), "event", "gateway_access");
                        try (TraceContext.Scope ignored = TraceContext.open(context)) {
                            var logger = LoggerFactory.getLogger("bookworm.gateway");
                            if (failed || status >= 400 || elapsed >= slowThreshold) logger.warn("网关请求异常或超过耗时阈值");
                            else logger.info("网关请求完成");
                        }
                    }).contextWrite(context -> context.put(TraceContext.ATTRIBUTE, traceId));
        });
    }

    @Override
    public int getOrder() { return Ordered.HIGHEST_PRECEDENCE; }
}
