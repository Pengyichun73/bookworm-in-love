package com.peng.tingshu.user.service;

import com.mongodb.client.MongoClients;
import com.peng.tingshu.common.execption.GuiguException;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.jdbc.core.JdbcTemplate;

public class CreatorCertificationChecks {
    private static int passed;
    private static void check(boolean condition, String name) {
        if (!condition) throw new AssertionError(name);
        passed++;
        System.out.println("PASS " + name);
    }
    private static void rejects(Runnable operation, int code, String name) {
        try { operation.run(); throw new AssertionError(name); }
        catch (GuiguException expected) { check(expected.getCode() == code, name); }
    }
    private static CreatorCertificationService.Application application(long revision) {
        return new CreatorCertificationService.Application(revision, "singer", "隔离认证样例", "https://example.org/identity", "仅用于隔离数据库验证", true);
    }
    public static void main(String[] args) throws Exception {
        String database = System.getenv("CERTIFICATION_TEST_DATABASE");
        if (database == null || !database.matches("bookworm_cert_check_[a-f0-9]{16}")) throw new IllegalArgumentException("Isolated database required");
        try (var client = MongoClients.create(System.getenv("CERTIFICATION_TEST_MONGO"))) {
            MongoTemplate mongo = new MongoTemplate(client, database);
            if (client.listDatabaseNames().into(new java.util.ArrayList<>()).contains(database)) throw new IllegalStateException("Refuse existing database");
            JdbcTemplate jdbc = new JdbcTemplate() {
                @Override public <T> T queryForObject(String sql, Class<T> type, Object... values) { return type.cast(((Long) values[0]) < 90L); }
            };
            var service = new CreatorCertificationService(mongo, actor -> actor == 3L ? List.of("SUPER_ADMIN") : List.of("USER"), jdbc);
            try {
                check(service.own(1L) == null, "empty own record");
                CreatorCertificationService.validate(application(0));
                rejects(() -> CreatorCertificationService.validate(new CreatorCertificationService.Application(0L, "admin", "name", "https://example.org", "proof", true)), 400, "unknown type rejected");
                rejects(() -> CreatorCertificationService.validate(new CreatorCertificationService.Application(0L, "singer", "name", "javascript:alert(1)", "proof", true)), 400, "unsafe proof scheme rejected");
                rejects(() -> CreatorCertificationService.validate(new CreatorCertificationService.Application(0L, "singer", "name", "https://example.org", "proof", false)), 400, "rights confirmation required");
                var pending = service.apply(1L, application(0));
                check(pending.revision() == 1 && pending.status().equals("pending"), "application stored");
                check(service.own(2L) == null, "second account cannot read first account materials");
                check(service.badge(1L).isEmpty(), "pending not public");
                rejects(() -> service.apply(1L, application(0)), 409, "duplicate application refused");
                rejects(() -> service.list(2L, 0), 403, "ordinary account cannot read review list");
                rejects(() -> service.review(2L, 1L, new CreatorCertificationService.Review(1L, "approved", "已核对")), 403, "ordinary account cannot approve");
                service.apply(3L, application(0));
                rejects(() -> service.review(3L, 3L, new CreatorCertificationService.Review(1L, "approved", "已核对")), 403, "self review forbidden");
                var approved = service.review(3L, 1L, new CreatorCertificationService.Review(1L, "approved", "隔离核验"));
                check(approved.revision() == 2 && approved.events().size() == 2, "decision and event atomically stored");
                check(service.badge(1L).keySet().equals(java.util.Set.of("type", "name", "label")), "public response excludes evidence and actors");
                rejects(() -> service.review(3L, 1L, new CreatorCertificationService.Review(1L, "rejected", "旧版本")), 409, "stale decision refused");
                service.review(3L, 1L, new CreatorCertificationService.Review(2L, "revoked", "隔离撤销"));
                check(service.badge(1L).isEmpty(), "revocation immediately removes badge");
                service.apply(1L, application(3));
                service.review(3L, 1L, new CreatorCertificationService.Review(4L, "rejected", "证据不足"));
                check(service.own(1L).status().equals("rejected"), "rejection preserves application");
                rejects(() -> service.apply(91L, application(0)), 404, "disabled account rejected");
                var start = new CountDownLatch(1);
                var successes = new AtomicInteger();
                var conflicts = new AtomicInteger();
                Runnable submit = () -> {
                    try { start.await(); service.apply(2L, application(0)); successes.incrementAndGet(); }
                    catch (GuiguException expected) { if (expected.getCode() == 409) conflicts.incrementAndGet(); else throw expected; }
                    catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
                };
                Thread first = new Thread(submit); Thread second = new Thread(submit);
                first.start(); second.start(); start.countDown(); first.join(); second.join();
                check(successes.get() == 1 && conflicts.get() == 1, "concurrent insert has one winner");
                check(service.list(3L, 1).stream().allMatch(row -> row.id() > 1), "review cursor pagination");
                System.out.println("PASSED " + passed);
            } finally { client.getDatabase(database).drop(); }
        }
    }
}
