import com.peng.tingshu.ai.service.AiExecution;
import com.peng.tingshu.ai.service.AiStreamRegistry;
import com.peng.tingshu.ai.service.ChatSessionService;
import com.peng.tingshu.ai.vo.ChatResponse;
import com.peng.tingshu.common.execption.GuiguException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public class AiSessionChecks {
    private static int passed;
    private static final String TRACE = "0123456789abcdef0123456789abcdef";
    private static void check(boolean value, String label) {
        if (!value) throw new AssertionError(label);
        passed++; System.out.println("PASS " + label);
    }
    private static void rejects(Runnable operation, int code, String label) {
        try { operation.run(); throw new AssertionError(label); }
        catch (GuiguException failure) { check(failure.getCode() == code, label); }
    }

    public static void main(String[] args) throws Exception {
        AiExecution execution = new AiExecution(null, null);
        AtomicInteger cancellations = new AtomicInteger();
        execution.onCancel(cancellations::incrementAndGet);
        execution.markUserCancelled(); execution.cancel();
        check(execution.isCancelled() && execution.isUserCancelled() && cancellations.get() == 1, "user-cancel-idempotent-and-distinct");
        try { execution.complete(() -> { throw new AssertionError("cancelled write"); }); throw new AssertionError("cancelled completion"); }
        catch (CancellationException expected) { check(!execution.isCompleted(), "cancel-before-completion-prevents-write"); }
        AiExecution completed = new AiExecution(null, null);
        completed.complete(() -> {}); completed.markUserCancelled();
        check(completed.isCompleted() && !completed.isCancelled() && !completed.isUserCancelled(), "completed-not-relabelled-cancelled");
        AiExecution disconnected = new AiExecution(null, null); disconnected.cancel();
        check(disconnected.isCancelled() && !disconnected.isUserCancelled(), "disconnect-distinct-from-user-cancel");
        AiExecution competing = new AiExecution(null, null);
        CountDownLatch saving = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Thread writer = new Thread(() -> competing.complete(() -> { saving.countDown(); try { if (!release.await(3, TimeUnit.SECONDS)) throw new AssertionError("save deadline"); } catch (InterruptedException failure) { throw new AssertionError(failure); } }));
        writer.start(); check(saving.await(3, TimeUnit.SECONDS), "completion-entered-final-write");
        Thread stopper = new Thread(competing::markUserCancelled); stopper.start(); release.countDown();
        writer.join(3000); stopper.join(3000);
        check(!writer.isAlive() && !stopper.isAlive() && competing.isCompleted() && !competing.isCancelled(), "completion-cancel-linearized");

        var registry = new AiStreamRegistry();
        var active = new AiStreamRegistry.ActiveStream(71L, "account-session", "offline", new AiExecution(null, null));
        FutureTask<Void> task = new FutureTask<>(() -> null); active.future.set(task);
        registry.register(TRACE, active);
        rejects(() -> registry.cancel(TRACE, "account-session", 72L), 403, "other-account-cannot-stop");
        rejects(() -> registry.cancel(TRACE, "other-session", 71L), 403, "wrong-session-cannot-stop");
        rejects(() -> registry.cancel(TRACE, "account-session", null), 403, "guest-cannot-stop-authenticated-task");
        check(!active.execution.isCancelled(), "denied-cancel-does-not-mutate-task");
        check("cancelled".equals(registry.cancel(TRACE.toUpperCase(), "account-session", 71L)) && task.isCancelled(), "owner-cancel-stops-future");
        check(active.userCancelled.get() && active.execution.isUserCancelled(), "user-cancel-propagates-both-flags");
        active.append("已输出片段"); check("已输出片段".equals(active.partialAnswer()), "partial-answer-buffer-preserved");
        registry.unregister(TRACE, active);
        check("not_found_or_finished".equals(registry.cancel(TRACE, "account-session", 71L)), "finished-cancel-idempotent");
        rejects(() -> registry.cancel("bad", "account-session", 71L), 400, "invalid-trace-rejected");
        var guest = new AiStreamRegistry.ActiveStream(null, "guest-session", "offline", new AiExecution(null, null));
        registry.register(TRACE, guest);
        rejects(() -> registry.cancel(TRACE, "guest-session", 71L), 403, "logged-user-cannot-inherit-guest-task");
        rejects(() -> registry.cancel(TRACE, "wrong", null), 403, "guest-needs-exact-session");
        check("cancelled".equals(registry.cancel(TRACE, "guest-session", null)), "guest-own-session-cancel");
        registry.unregister(TRACE, guest);

        class Transactions extends AbstractPlatformTransactionManager {
            int commits; int rollbacks;
            @Override protected Object doGetTransaction() { return new Object(); }
            @Override protected void doBegin(Object transaction, TransactionDefinition definition) { }
            @Override protected void doCommit(DefaultTransactionStatus status) { commits++; }
            @Override protected void doRollback(DefaultTransactionStatus status) { rollbacks++; }
        }
        class MemoryJdbc extends JdbcTemplate {
            final List<String> writes = new ArrayList<>();
            final List<Object[]> arguments = new ArrayList<>();
            boolean deleted; boolean failAssistant; boolean expired; boolean existing;
            @Override public int update(String sql, Object... values) {
                check(sql.chars().filter(value -> value == '?').count() == values.length, "write-placeholder-count");
                writes.add(sql); arguments.add(values);
                if (failAssistant && sql.contains("'assistant'")) throw new IllegalStateException("simulated storage failure");
                return 1;
            }
            @Override public Map<String, Object> queryForMap(String sql, Object... values) {
                return Map.of("id", 1L, "is_deleted", deleted ? 1 : 0, "update_time", Timestamp.valueOf(LocalDateTime.now().minusDays(expired ? 31 : 0)));
            }
            @Override public List<Map<String, Object>> queryForList(String sql, Object... values) {
                check(sql.chars().filter(value -> value == '?').count() == values.length, "read-placeholder-count");
                check(sql.contains("user_id=?"), "session-query-user-scoped");
                if (sql.startsWith("SELECT id,is_deleted")) return List.of(new HashMap<>(queryForMap(sql, values)));
                if (sql.startsWith("SELECT id FROM ai_chat_session")) return deleted ? List.of() : List.of(Map.of("id", 1L));
                if (sql.contains("SELECT role,content,status") && existing) return List.of(Map.of("role", "user", "content", "other-question", "status", "completed"));
                if (sql.contains("SELECT u.content")) return new ArrayList<>();
                return new ArrayList<>();
            }
        }
        var jdbc = new MemoryJdbc(); var transactions = new Transactions();
        var sessions = new ChatSessionService(null, jdbc, transactions, new com.fasterxml.jackson.databind.ObjectMapper(), 30);
        var response = new ChatResponse(); response.setAnswer("公开回答"); response.setTraceId(TRACE);
        response.setRetrievalMode("keyword"); response.setQueryStatus("ok"); response.setToolsUsed(List.of("queryPublicFaq"));
        response.setBusinessEvidence(List.of(new com.peng.tingshu.vo.album.CatalogEvidence(27L, "公开作品", "/album/27", "公开简介", "catalog")));
        response.setRanking(new com.peng.tingshu.ai.vo.RankingSnapshot(1L, "公开分类", "play", "累计播放", "2026-12-08", false, 1,
                List.of(new com.peng.tingshu.ai.vo.RankingSnapshot.Entry(1, 27L, "公开作品", "整理账号", 1, 0, "/album/27"))));
        sessions.record(null, "guest", "问题", TRACE, "completed", response, null);
        check(jdbc.writes.isEmpty(), "anonymous-never-persisted");
        String credential = "check-only-" + java.util.UUID.randomUUID();
        sessions.record(71L, "session", "密码是 " + credential, TRACE, "completed", response, null);
        check(transactions.commits == 1 && jdbc.writes.size() == 4, "user-assistant-header-commit-one-transaction");
        check(jdbc.arguments.stream().flatMap(java.util.Arrays::stream).noneMatch(value -> value instanceof String text && text.contains(credential)), "credential-redacted-before-storage");
        check(jdbc.writes.stream().noneMatch(sql -> sql.contains("pending") || sql.contains("generating")), "no-pending-records-written");
        Object payload = jdbc.arguments.get(2)[7];
        check(payload.toString().contains("queryPublicFaq") && payload.toString().contains("latencyMs") && payload.toString().contains("公开简介") && payload.toString().contains("dimensionLabel"), "structured-card-payload-retained");
        jdbc.writes.clear(); jdbc.arguments.clear();
        sessions.record(71L, "session", "问题", TRACE, "cancelled", null, "半截回答");
        check("半截回答".equals(jdbc.arguments.get(2)[3]) && "cancelled".equals(jdbc.arguments.get(2)[4]) && jdbc.arguments.get(2)[7] == null, "cancelled-partial-not-completed-payload");
        jdbc.writes.clear(); jdbc.arguments.clear(); jdbc.deleted = true;
        sessions.record(71L, "session", "问题", TRACE, "completed", response, null);
        check(jdbc.writes.size() == 1, "deleted-session-never-resurrected");
        rejects(() -> sessions.messages(71L, "session"), 404, "deleted-messages-not-visible");
        rejects(() -> sessions.list(null, 30), 401, "history-requires-login");
        jdbc.deleted = false; jdbc.expired = true;
        rejects(() -> sessions.load(71L, "session"), 410, "expired-context-not-loaded");
        jdbc.expired = false; jdbc.existing = true;
        rejects(() -> sessions.record(71L, "session", "问题", TRACE, "completed", response, null), 409, "trace-reuse-with-different-question-rejected");
        jdbc.existing = false; jdbc.failAssistant = true;
        int before = transactions.rollbacks;
        try { sessions.record(71L, "session", "问题", TRACE, "completed", response, null); throw new AssertionError("failed storage"); }
        catch (IllegalStateException expected) { check(transactions.rollbacks == before + 1, "message-write-failure-requests-transaction-rollback"); }
        System.out.println("PASSED=" + passed);
    }
}
