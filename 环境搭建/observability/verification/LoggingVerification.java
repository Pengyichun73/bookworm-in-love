import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.LoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxy;
import ch.qos.logback.core.AppenderBase;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.peng.tingshu.account.mapper.UserAccountDetailMapper;
import com.peng.tingshu.account.service.impl.UserAccountServiceImpl;
import com.peng.tingshu.common.interceptor.FeignInterceptor;
import com.peng.tingshu.common.rabbit.trace.RabbitTraceAutoConfiguration;
import com.peng.tingshu.common.rabbit.trace.RabbitTraceMessagePostProcessor;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.trace.*;
import com.peng.tingshu.gateway.filter.TraceGlobalFilter;
import feign.RequestTemplate;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.boot.logging.LoggingInitializationContext;
import org.springframework.boot.logging.logback.LogbackLoggingSystem;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.http.server.reactive.ReactorHttpHandlerAdapter;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.adapter.WebHttpHandlerBuilder;
import reactor.core.publisher.Mono;
import reactor.netty.DisposableServer;
import reactor.netty.http.server.HttpServer;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

public class LoggingVerification {
    private static final String TRACE = "0123456789abcdef0123456789abcdef";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final LoggerContext LOGS = (LoggerContext) LoggerFactory.getILoggerFactory();
    private static final Capture AUDIT = new Capture();
    private static final Capture TECHNICAL = new Capture();
    private static final List<Map<String, Object>> RESULTS = new ArrayList<>();
    private static Path projectRoot;
    private static Path workDirectory;

    public static void main(String[] arguments) throws Exception {
        projectRoot = Path.of(arguments[0]);
        workDirectory = Path.of(arguments[1]);
        LOGS.reset();
        attach(TECHNICAL, LOGS.getLogger(Logger.ROOT_LOGGER_NAME));
        Logger auditLogger = LOGS.getLogger("bookworm.audit");
        auditLogger.setAdditive(false);
        attach(AUDIT, auditLogger);
        encodingCases();
        contextCases();
        servletCases();
        messagingCases();
        auditCases();
        gatewayCases();
        fileCases();
        long failed = RESULTS.stream().filter(result -> !Boolean.TRUE.equals(result.get("passed"))).count();
        JSON.writerWithDefaultPrettyPrinter().writeValue(workDirectory.resolve("java-results.json").toFile(),
                Map.of("suite", "Java logging", "total", RESULTS.size(), "failed", failed, "cases", RESULTS));
        LOGS.stop();
        System.out.println("Java cases=" + RESULTS.size() + " failed=" + failed);
        if (failed != 0) System.exit(1);
    }

    private static void encodingCases() {
        run("ENC-01", "valid single-line JSON and context", () -> {
            String output = encode(event("synthetic 中文\nsecond line", Map.of("traceId", TRACE, "httpStatus", "200", "durationMs", "12")));
            JsonNode entry = JSON.readTree(output);
            require(output.lines().count() == 1 && output.endsWith("\n"), "one physical JSON line required");
            require(entry.path("message").asText().equals("synthetic 中文\nsecond line"), "message changed");
            require(entry.path("traceId").asText().equals(TRACE) && entry.path("httpStatus").asInt() == 200, "context lost");
            require(!entry.path("eventId").asText().isBlank(), "eventId missing");
        });
        run("ENC-02", "opaque Authorization bearer is fully redacted", () -> {
            String output = encode(event("Authorization: Bearer opaque-private-credential", Map.of()));
            require(!output.contains("opaque-private-credential"), "opaque bearer credential leaked");
        });
        run("ENC-03", "quoted password with spaces is fully redacted", () -> {
            String output = encode(event("password=\"alpha-private beta-private\"", Map.of()));
            require(!output.contains("alpha-private") && !output.contains("beta-private"), "quoted password suffix leaked");
        });
        run("ENC-04", "escaped quotes do not end secret redaction early", () -> {
            String output = encode(event("{\"password\":\"alpha-private\\\" beta-private\"}", Map.of()));
            require(!output.contains("alpha-private") && !output.contains("beta-private"), "escaped quoted credential leaked");
        });
        run("ENC-05", "invalid and unknown MDC values are not exported", () -> {
            JsonNode entry = JSON.readTree(encode(event("safe", Map.of("traceId", "bad", "durationMs", "bad", "userId", "token=private",
                    "authorization", "opaque-private", "requestUri", "/api/example?password=private"))));
            require(entry.path("traceId").isNull() && entry.path("durationMs").isNull(), "invalid typed values retained");
            require(!entry.has("authorization") && entry.path("requestUri").asText().equals("/api/example"), "unsafe context retained");
        });
        run("ENC-06", "formatting fault retains a collectable safe envelope", () -> {
            LoggingEvent broken = new LoggingEvent() {
                @Override public String getFormattedMessage() { throw new IllegalStateException("synthetic-private"); }
            };
            broken.setLevel(Level.INFO);
            broken.setTimeStamp(Instant.now().toEpochMilli());
            broken.setMDCPropertyMap(Map.of("traceId", TRACE));
            JsonNode entry = JSON.readTree(encode(broken));
            require(entry.path("event").asText().equals("log_encoding_failed"), "fallback event missing");
            require(entry.path("service").asText().equals("service-verification") && !entry.path("eventId").asText().isBlank(), "fallback not collectable");
            require(entry.path("traceId").asText().equals(TRACE) && !entry.toString().contains("synthetic-private"), "fallback privacy/context failed");
        });
        run("ENC-07", "exception chain is bounded without exception messages", () -> {
            RuntimeException failure = new RuntimeException("synthetic-private", new IllegalArgumentException("other-private"));
            StackTraceElement[] frames = new StackTraceElement[1000];
            Arrays.fill(frames, new StackTraceElement("SyntheticClass", "syntheticMethod", "Synthetic.java", 123));
            failure.setStackTrace(frames);
            LoggingEvent entry = event("safe", Map.of());
            entry.setThrowableProxy(new ThrowableProxy(failure));
            String output = encode(entry);
            String stack = JSON.readTree(output).path("exception").asText();
            require(stack.length() <= 12000 && stack.contains("RuntimeException"), "stack bound/type failed");
            require(!output.contains("synthetic-private") && !output.contains("other-private"), "exception message leaked");
        });
        run("ENC-08", "ordinary text remains readable and oversized messages are bounded", () -> {
            JsonNode entry = JSON.readTree(encode(event("ordinary business text " + "x".repeat(20000), Map.of())));
            require(entry.path("message").asText().startsWith("ordinary business text ") && entry.path("message").asText().length() == 16000, "message bound/readability failed");
        });
    }

    private static void contextCases() {
        run("CTX-01", "invalid trace regenerates and valid trace normalizes", () -> {
            require(TraceContext.normalize(TRACE.toUpperCase(Locale.ROOT)).equals(TRACE), "valid ID changed");
            require(TraceContext.normalize("bad").matches("[a-f0-9]{32}"), "invalid ID not regenerated");
        });
        run("CTX-02", "nested exceptional scope restores the caller", () -> {
            MDC.put("sentinel", "caller");
            try {
                try (TraceContext.Scope ignored = TraceContext.open(Map.of("traceId", TRACE))) {
                    require("caller".equals(MDC.get("sentinel")) == false, "ambient context was retained");
                    throw new IllegalStateException("synthetic");
                }
            } catch (IllegalStateException expected) { }
            require("caller".equals(MDC.get("sentinel")) && MDC.get("traceId") == null, "caller context not restored");
        });
        run("CTX-03", "actual worker executes captured context and restores its own context", () -> {
            var executor = Executors.newSingleThreadExecutor();
            try {
                executor.submit(() -> MDC.put("sentinel", "worker")).get(5, TimeUnit.SECONDS);
                MDC.put("traceId", TRACE);
                AtomicReference<String> observed = new AtomicReference<>();
                Runnable wrapped = TraceContext.wrap(() -> observed.set(TraceContext.currentId()));
                MDC.clear();
                executor.submit(wrapped).get(5, TimeUnit.SECONDS);
                require(TRACE.equals(observed.get()), "worker trace not propagated");
                require("worker".equals(executor.submit(() -> MDC.get("sentinel")).get(5, TimeUnit.SECONDS)), "worker context leaked");
            } finally { executor.shutdownNow(); }
        });
        run("CTX-04", "sensitive path segments and query are removed", () -> {
            require(TraceContext.safePath("/api/websocket/7/private-token?token=more").equals("/api/websocket/7/{token}"), "websocket token retained");
            require(TraceContext.safePath("/wxLogin/wxLogin/private-code").equals("/wxLogin/wxLogin/{code}"), "login code retained");
        });
    }

    private static void servletCases() {
        run("HTTP-01", "response Result and Feign share the actual inbound trace", () -> {
            ServletFixture fixture = new ServletFixture("/api/verification", TRACE.toUpperCase(Locale.ROOT));
            MDC.put("sentinel", "caller");
            new TraceFilter(1000).doFilter(fixture.request, fixture.response, (request, response) -> {
                RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(fixture.request));
                RequestTemplate template = new RequestTemplate();
                new FeignInterceptor().apply(template);
                require(template.headers().get("X-Trace-Id").contains(TRACE), "Feign trace lost");
                Result<String> body = Result.ok("synthetic");
                new TraceResponseAdvice().beforeBodyWrite(body, null, MediaType.APPLICATION_JSON, MappingJackson2HttpMessageConverter.class,
                        new ServletServerHttpRequest(fixture.request), new ServletServerHttpResponse(fixture.response));
                require(TRACE.equals(body.getTraceId()), "body trace lost");
            });
            require(TRACE.equals(fixture.headers.get("X-Trace-Id")), "response header lost");
            require("caller".equals(MDC.get("sentinel")) && MDC.get("traceId") == null, "servlet MDC leak");
        });
        run("HTTP-02", "business failure remains WARN even with HTTP 200", () -> {
            ServletFixture fixture = new ServletFixture("/api/verification", "bad");
            new TraceFilter(1000).doFilter(fixture.request, fixture.response, (request, response) -> request.setAttribute("trace.businessCode", 400));
            ILoggingEvent access = lastTechnical("bookworm.access");
            require(access.getLevel() == Level.WARN && "200".equals(access.getMDCPropertyMap().get("httpStatus")), "business failure classification wrong");
            require(fixture.headers.get("X-Trace-Id").matches("[a-f0-9]{32}"), "missing regenerated response trace");
        });
        run("HTTP-03", "exceptions preserve identity and restore caller context", () -> {
            ServletFixture fixture = new ServletFixture("/api/verification", TRACE);
            ServletException original = new ServletException("synthetic");
            try {
                new TraceFilter(1000).doFilter(fixture.request, fixture.response, (request, response) -> { throw original; });
                throw new AssertionError("exception swallowed");
            } catch (ServletException actual) { require(actual == original, "original exception replaced"); }
            require("500".equals(lastTechnical("bookworm.access").getMDCPropertyMap().get("httpStatus")), "failed access not 500");
            require(MDC.get("traceId") == null, "failed access leaked context");
        });
        run("HTTP-04", "health access is excluded without losing response trace", () -> {
            ServletFixture fixture = new ServletFixture("/health", TRACE);
            new TraceFilter(1000).doFilter(fixture.request, fixture.response, (request, response) -> { });
            require(TECHNICAL.events.stream().noneMatch(entry -> entry.getLoggerName().equals("bookworm.access")), "health produced access noise");
            require(TRACE.equals(fixture.headers.get("X-Trace-Id")), "health response trace missing");
        });
    }

    private static void messagingCases() {
        run("MQ-01", "producer metadata preserves body", () -> {
            byte[] body = "synthetic body".getBytes(StandardCharsets.UTF_8);
            Message message = new Message(body, new MessageProperties());
            new RabbitTraceMessagePostProcessor(TRACE, "message-7").postProcessMessage(message);
            require(Arrays.equals(body, message.getBody()) && TRACE.equals(message.getMessageProperties().getHeader("X-Trace-Id")), "message changed or trace lost");
            require("message-7".equals(message.getMessageProperties().getMessageId()), "messageId lost");
        });
        run("MQ-02", "consumer AOP restores caller and handles historical messages", () -> {
            Consumer target = new Consumer();
            AspectJProxyFactory factory = new AspectJProxyFactory(target);
            factory.addAspect(new RabbitTraceAutoConfiguration.ListenerTraceAdvice());
            Consumer proxy = factory.getProxy();
            MDC.put("sentinel", "caller");
            proxy.handle(new Message(new byte[]{1}, new MessageProperties()));
            require(target.trace.matches("[a-f0-9]{32}"), "historical message trace not generated");
            require("caller".equals(MDC.get("sentinel")) && MDC.get("traceId") == null, "consumer context leak");
        });
        run("MQ-03", "consumer failure preserves exception and incoming trace", () -> {
            Consumer target = new Consumer();
            AspectJProxyFactory factory = new AspectJProxyFactory(target);
            factory.addAspect(new RabbitTraceAutoConfiguration.ListenerTraceAdvice());
            Consumer proxy = factory.getProxy();
            Message message = new Message(new byte[]{0}, new MessageProperties());
            message.getMessageProperties().setHeader("X-Trace-Id", TRACE);
            try { proxy.handle(message); throw new AssertionError("consumer exception swallowed"); }
            catch (IllegalStateException actual) { require(actual == target.failure, "consumer exception replaced"); }
            require(TRACE.equals(target.trace) && MDC.get("traceId") == null, "consumer failure trace wrong");
        });
    }

    private static void auditCases() {
        run("AUD-01", "no-transaction audit never claims a commit", () -> {
            MDC.put("traceId", TRACE);
            writer().record(fields(), "RETURNED", "method_returned_not_proof_of_business_commit");
            require(AUDIT.events.size() == 1 && "not_observed".equals(audit().get("transactionPhase")), "unobserved commit misrepresented");
            require(TRACE.equals(MDC.get("traceId")) && MDC.get("action") == null, "audit context leak");
        });
        run("AUD-02", "disabled audit has no output", () -> {
            new AuditLogWriter(environment(Map.of("TRACE_AUDIT_ENABLED", "false"))).record(fields(), "RETURNED", "synthetic");
            require(AUDIT.events.isEmpty(), "disabled audit emitted");
        });
        run("AUD-03", "commit defers audit until transaction completion", () -> {
            TransactionTemplate transaction = new TransactionTemplate(new MemoryTransactions());
            transaction.execute(status -> {
                writer().record(fields(), "RETURNED", "synthetic");
                require(AUDIT.events.isEmpty(), "audit emitted before commit");
                return null;
            });
            require(AUDIT.events.size() == 1 && "local_transaction_committed".equals(audit().get("transactionPhase")), "commit audit wrong");
        });
        run("AUD-04", "rollback is not recorded as a successful return", () -> {
            new TransactionTemplate(new MemoryTransactions()).execute(status -> {
                writer().record(fields(), "RETURNED", "synthetic");
                status.setRollbackOnly();
                return null;
            });
            require(AUDIT.events.size() == 1 && "ROLLED_BACK".equals(audit().get("result")), "rollback outcome wrong");
        });
        run("AUD-05", "invalid audit config does not interrupt business", () -> {
            new AuditLogWriter(environment(Map.of("TRACE_AUDIT_ENABLED", "invalid"))).record(fields(), "RETURNED", "synthetic");
            require(AUDIT.events.isEmpty() && !TECHNICAL.events.isEmpty(), "audit failure was not observable");
        });
        run("AUD-06", "real annotation extracts ID and preserves returned result", () -> {
            AuditedWork proxy = auditedProxy(new AuditedWork());
            Result<String> result = proxy.success();
            require("order-7".equals(result.getData()) && "order-7".equals(audit().get("resourceId")), "annotation ID/result wrong");
            require("RETURNED".equals(audit().get("result")), "returned result classified wrong");
        });
        run("AUD-07", "real annotation records a non-200 result as FAILED", () -> {
            auditedProxy(new AuditedWork()).rejected();
            require("FAILED".equals(audit().get("result")), "business rejection misclassified");
        });
        run("AUD-08", "real annotation preserves thrown business exception", () -> {
            AuditedWork target = new AuditedWork();
            try { auditedProxy(target).failure(); throw new AssertionError("business exception swallowed"); }
            catch (IllegalStateException actual) { require(actual == target.failure, "business exception replaced"); }
            require("FAILED".equals(audit().get("result")), "throwing audit not failed");
        });
        run("AUD-09", "ledger self-invocation emits exactly once without a proxy", () -> {
            LedgerWork target = ledger(null);
            target.selfCall();
            require(AUDIT.events.size() == 1 && "BALANCE_LEDGER_WRITE".equals(audit().get("action")), "ledger self call missing or duplicated");
            require(!encode(AUDIT.events.getFirst()).contains("private-ledger-content"), "ledger content leaked");
        });
        run("AUD-10", "ledger insert failure emits once and preserves exception", () -> {
            IllegalStateException original = new IllegalStateException("synthetic private insert");
            try { ledger(original).selfCall(); throw new AssertionError("insert exception swallowed"); }
            catch (IllegalStateException actual) { require(actual == original, "insert exception replaced"); }
            require(AUDIT.events.size() == 1 && "FAILED".equals(audit().get("result")), "ledger failure missing");
        });
        run("AUD-11", "invalid audit configuration cannot prevent the annotated business call", () -> {
            StandardEnvironment invalid = environment(Map.of("TRACE_AUDIT_ENABLED", "invalid"));
            AspectJProxyFactory factory = new AspectJProxyFactory(new AuditedWork());
            factory.addAspect(new AuditLogAspect(invalid, new AuditLogWriter(invalid)));
            AuditedWork proxy = factory.getProxy();
            require("order-7".equals(proxy.success().getData()), "audit config blocked business result");
            require(AUDIT.events.isEmpty() && !TECHNICAL.events.isEmpty(), "bad configuration not safely diagnosed");
        });
    }

    private static void gatewayCases() {
        run("GW-01", "real local HTTP responses expose trace on 200, 404 and 500 without duplicate access", () -> {
            TraceGlobalFilter filter = new TraceGlobalFilter();
            AtomicReference<String> forwarded = new AtomicReference<>();
            var handler = WebHttpHandlerBuilder.webHandler(exchange -> filter.filter(exchange,
                    (org.springframework.cloud.gateway.filter.GatewayFilterChain) downstream -> {
                        forwarded.set(downstream.getRequest().getHeaders().getFirst("X-Trace-Id"));
                        String path = downstream.getRequest().getPath().value();
                        if (path.equals("/failure")) return Mono.error(new IllegalStateException("synthetic"));
                        downstream.getResponse().setStatusCode(path.equals("/missing") ? HttpStatus.NOT_FOUND : HttpStatus.OK);
                        return downstream.getResponse().setComplete();
                    })).filter(filter).build();
            DisposableServer server = HttpServer.create().host("127.0.0.1").port(0).handle(new ReactorHttpHandlerAdapter(handler)).bindNow(Duration.ofSeconds(5));
            try (HttpClient client = HttpClient.newHttpClient()) {
                int[] statuses = {200, 404, 500};
                String[] paths = {"/normal", "/missing", "/failure"};
                for (int index = 0; index < paths.length; index++) {
                    HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.port() + paths[index]))
                            .header("X-Trace-Id", index == 1 ? "invalid" : TRACE).timeout(Duration.ofSeconds(5)).build();
                    HttpResponse<Void> response = client.send(request, HttpResponse.BodyHandlers.discarding());
                    require(response.statusCode() == statuses[index], "wire HTTP status wrong");
                    String trace = response.headers().firstValue("X-Trace-Id").orElse("");
                    require(trace.matches("[a-f0-9]{32}") && trace.equals(forwarded.get()), "wire trace missing or changed");
                }
                await(() -> TECHNICAL.events.stream().filter(entry -> entry.getLoggerName().equals("bookworm.gateway")).count() == 3, "gateway access count not exactly one per request");
            } finally { server.disposeNow(Duration.ofSeconds(5)); }
        });
    }

    private static void fileCases() {
        Path root = workDirectory.resolve("file-fixtures");
        Path service = root.resolve("service-verification");
        Path oldArchive = service.resolve("app." + LocalDate.now().minusDays(10) + ".0.log");
        Map<String, String> overrides = Map.of("TRACE_LOG_DIR", root.toString(), "TRACE_APP_MAX_FILE_SIZE", "1KB",
                "TRACE_APP_TOTAL_SIZE_CAP", "32KB", "TRACE_AUDIT_MAX_FILE_SIZE", "1KB", "TRACE_AUDIT_TOTAL_SIZE_CAP", "32KB");
        Map<String, String> previous = new HashMap<>();
        overrides.forEach((key, value) -> { previous.put(key, System.getProperty(key)); System.setProperty(key, value); });
        try {
            run("FILE-01", "real configuration writes JSON and isolates audit", () -> {
                Files.createDirectories(service);
                Files.writeString(oldArchive, "synthetic old archive");
                for (String prefix : List.of("app", "audit")) {
                    for (int index = 0; index < 2; index++) {
                        Files.writeString(service.resolve(prefix + "." + LocalDate.now() + "." + index + ".log"), "x".repeat(18000));
                    }
                }
                LOGS.getStatusManager().clear();
                loadLogback();
                LOGS.getLogger(Logger.ROOT_LOGGER_NAME).detachAppender("CONSOLE");
                LOGS.getLogger("verification.file").info("synthetic application marker");
                writer().record(fields(), "RETURNED", "synthetic");
                List<String> technical = Files.readAllLines(service.resolve("app.log"));
                List<String> audit = Files.readAllLines(service.resolve("audit.log"));
                require(technical.stream().noneMatch(line -> line.contains("business_audit")), "audit duplicated in app file");
                require(audit.size() == 1 && JSON.readTree(audit.getFirst()).path("category").asText().equals("audit"), "audit file missing or invalid");
                for (String line : technical) JSON.readTree(line);
                require(technical.stream().anyMatch(line -> line.contains("synthetic application marker")), "application file missing marker");
            });
            run("FILE-02", "real size rollover cleans old archives within configured budget", () -> {
                for (int index = 0; index < 8; index++) {
                    LOGS.getLogger("verification.file").info("synthetic rolling {}", "x".repeat(512));
                    LOGS.getLogger("bookworm.audit").info("synthetic audit rolling {}", "x".repeat(512));
                }
                Thread.sleep(10100);
                LOGS.getLogger("verification.file").info("synthetic rollover trigger");
                LOGS.getLogger("bookworm.audit").info("synthetic audit rollover trigger");
                await(() -> {
                    try (var paths = Files.list(service)) {
                        List<Path> archives = paths.filter(path -> path.getFileName().toString().matches("(app|audit)\\.\\d{4}-\\d{2}-\\d{2}\\.\\d+\\.log")).toList();
                        for (String prefix : List.of("app", "audit")) {
                            long total = 0;
                            int count = 0;
                            boolean rolled = false;
                            for (Path path : archives) {
                                if (!path.getFileName().toString().startsWith(prefix + ".")) continue;
                                total += Files.size(path);
                                count++;
                                if (Files.readString(path).contains("synthetic rolling") || Files.readString(path).contains("synthetic audit rolling")) rolled = true;
                            }
                            if (count == 0 || total > 32768 || !rolled || !Files.exists(service.resolve(prefix + ".log"))) return false;
                        }
                        return !Files.exists(oldArchive);
                    } catch (java.nio.file.NoSuchFileException changedDuringCleanup) {
                        return false;
                    }
                }, "rolling/retention/cap did not converge in the temporary directory");
            });
            run("FILE-03", "file output failure is visible without throwing to business", () -> {
                Path blocked = workDirectory.resolve("blocked-log-root");
                Files.writeString(blocked, "synthetic blocker");
                System.setProperty("TRACE_LOG_DIR", blocked.toString());
                LOGS.reset();
                try { loadLogback(); } catch (IllegalStateException expected) { }
                LOGS.getLogger("verification.file").info("synthetic business continued");
                require(LOGS.getStatusManager().getCopyOfStatusList().stream().anyMatch(status -> status.getLevel() == 2), "output failure invisible");
            });
        } finally {
            previous.forEach((key, value) -> { if (value == null) System.clearProperty(key); else System.setProperty(key, value); });
        }
    }

    private static void loadLogback() {
        LogbackLoggingSystem system = new LogbackLoggingSystem(LoggingVerification.class.getClassLoader());
        system.beforeInitialize();
        system.initialize(new LoggingInitializationContext(environment(Map.of("spring.application.name", "service-verification"))),
                projectRoot.resolve("tingshu-server/common/common-util/src/main/resources/logback-spring.xml").toUri().toString(), null);
    }

    private static LoggingEvent event(String message, Map<String, String> context) {
        LoggingEvent entry = new LoggingEvent(LoggingVerification.class.getName(), LOGS.getLogger("verification.encoder"), Level.INFO, message, null, null);
        entry.setMDCPropertyMap(context);
        return entry;
    }

    private static String encode(ILoggingEvent event) {
        TraceJsonEncoder encoder = new TraceJsonEncoder();
        encoder.setContext(LOGS);
        encoder.setService("service-verification");
        return new String(encoder.encode(event), StandardCharsets.UTF_8);
    }

    private static StandardEnvironment environment(Map<String, ?> properties) {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("verification", new HashMap<>(properties)));
        return environment;
    }

    private static AuditLogWriter writer() { return new AuditLogWriter(environment(Map.of("TRACE_AUDIT_ENABLED", "true"))); }
    private static Map<String, String> fields() { return Map.of("action", "VERIFY", "resourceType", "order", "resourceId", "order-7", "userId", "7"); }
    private static Map<String, String> audit() { return AUDIT.events.getLast().getMDCPropertyMap(); }
    private static ILoggingEvent lastTechnical(String logger) { return TECHNICAL.events.stream().filter(entry -> entry.getLoggerName().equals(logger)).reduce((first, second) -> second).orElseThrow(); }

    private static AuditedWork auditedProxy(AuditedWork target) {
        AspectJProxyFactory factory = new AspectJProxyFactory(target);
        factory.addAspect(new AuditLogAspect(environment(Map.of("TRACE_AUDIT_ENABLED", "true")), writer()));
        return factory.getProxy();
    }

    private static LedgerWork ledger(RuntimeException failure) throws Exception {
        LedgerWork work = new LedgerWork();
        UserAccountDetailMapper mapper = (UserAccountDetailMapper) Proxy.newProxyInstance(LoggingVerification.class.getClassLoader(),
                new Class<?>[]{UserAccountDetailMapper.class}, (proxy, method, arguments) -> {
                    if (method.getName().equals("insert")) { if (failure != null) throw failure; return 1; }
                    return defaultValue(method.getReturnType());
                });
        for (var binding : Map.of("userAccountDetailMapper", mapper, "auditLogWriter", writer()).entrySet()) {
            Field field = UserAccountServiceImpl.class.getDeclaredField(binding.getKey());
            field.setAccessible(true);
            field.set(work, binding.getValue());
        }
        return work;
    }

    private static void attach(Capture capture, Logger logger) {
        capture.setContext(LOGS);
        capture.start();
        logger.setLevel(Level.INFO);
        logger.addAppender(capture);
    }

    private static void run(String id, String title, Checked action) {
        AUDIT.events.clear();
        TECHNICAL.events.clear();
        MDC.clear();
        try {
            action.run();
            RESULTS.add(Map.of("id", id, "title", title, "passed", true, "detail", ""));
            System.out.println("PASS " + id + " " + title);
        } catch (Throwable failure) {
            String detail = failure.getClass().getSimpleName() + ": " + failure.getMessage();
            RESULTS.add(Map.of("id", id, "title", title, "passed", false, "detail", detail));
            System.out.println("FAIL " + id + " " + detail);
        } finally {
            MDC.clear();
            RequestContextHolder.resetRequestAttributes();
            TransactionSynchronizationManager.clear();
        }
    }

    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
    private static void await(Condition condition, String message) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) { if (condition.check()) return; Thread.sleep(25); }
        throw new AssertionError(message);
    }
    private static Object defaultValue(Class<?> type) {
        if (type == boolean.class) return false;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        return null;
    }

    @FunctionalInterface private interface Checked { void run() throws Throwable; }
    @FunctionalInterface private interface Condition { boolean check() throws Exception; }

    public static class Capture extends AppenderBase<ILoggingEvent> {
        final List<ILoggingEvent> events = new CopyOnWriteArrayList<>();
        @Override protected void append(ILoggingEvent event) { event.prepareForDeferredProcessing(); events.add(event); }
    }
    public static class MemoryTransactions extends AbstractPlatformTransactionManager {
        @Override protected Object doGetTransaction() { return new Object(); }
        @Override protected void doBegin(Object transaction, TransactionDefinition definition) { }
        @Override protected void doCommit(DefaultTransactionStatus status) { }
        @Override protected void doRollback(DefaultTransactionStatus status) { }
    }
    public static class Consumer {
        String trace;
        final IllegalStateException failure = new IllegalStateException("synthetic");
        @RabbitListener(queues = "verification") public String handle(Message message) {
            trace = TraceContext.currentId();
            if (message.getBody()[0] == 0) throw failure;
            return "synthetic";
        }
    }
    public static class AuditedWork {
        final IllegalStateException failure = new IllegalStateException("synthetic");
        @AuditLog(action = "VERIFY", resourceType = "order", resourceId = "#result.data")
        public Result<String> success() { return Result.ok("order-7"); }
        @AuditLog(action = "VERIFY", resourceType = "order")
        public Result<Void> rejected() { return Result.build(null, 400, "synthetic"); }
        @AuditLog(action = "VERIFY", resourceType = "order")
        public void failure() { throw failure; }
    }
    public static class LedgerWork extends UserAccountServiceImpl {
        public void selfCall() { this.log(7L, new BigDecimal("12.34"), "private-ledger-content", "order-7", "1202"); }
    }
    public static class ServletFixture {
        final Map<String, Object> attributes = new HashMap<>();
        final Map<String, String> headers = new HashMap<>();
        final HttpServletRequest request;
        final HttpServletResponse response;
        int status = 200;
        ServletFixture(String path, String trace) {
            request = (HttpServletRequest) Proxy.newProxyInstance(LoggingVerification.class.getClassLoader(), new Class<?>[]{HttpServletRequest.class},
                    (proxy, method, arguments) -> switch (method.getName()) {
                        case "getHeader" -> "X-Trace-Id".equalsIgnoreCase((String) arguments[0]) ? trace : null;
                        case "getRequestURI" -> path;
                        case "getMethod" -> "GET";
                        case "getRemoteAddr" -> "127.0.0.1";
                        case "getDispatcherType" -> DispatcherType.REQUEST;
                        case "getAttribute" -> attributes.get(arguments[0]);
                        case "setAttribute" -> { attributes.put((String) arguments[0], arguments[1]); yield null; }
                        case "removeAttribute" -> { attributes.remove(arguments[0]); yield null; }
                        default -> defaultValue(method.getReturnType());
                    });
            response = (HttpServletResponse) Proxy.newProxyInstance(LoggingVerification.class.getClassLoader(), new Class<?>[]{HttpServletResponse.class},
                    (proxy, method, arguments) -> switch (method.getName()) {
                        case "getStatus" -> status;
                        case "setStatus" -> { status = (int) arguments[0]; yield null; }
                        case "setHeader" -> { headers.put((String) arguments[0], (String) arguments[1]); yield null; }
                        case "getHeader" -> headers.get(arguments[0]);
                        default -> defaultValue(method.getReturnType());
                    });
        }
    }
}
