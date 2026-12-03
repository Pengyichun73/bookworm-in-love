package com.peng.tingshu.common.trace;

import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Map;

public class AuditLogWriter {
    private final Environment environment;

    public AuditLogWriter(Environment environment) { this.environment = environment; }

    public void record(Map<String, String> fields, String result, String reason) {
        try {
            if (!environment.getProperty("TRACE_AUDIT_ENABLED", Boolean.class, true)) return;
            Map<String, String> context = TraceContext.snapshot();
            for (String key : new String[]{"action", "resourceType", "resourceId", "userId", "amount", "decision"}) {
                if (fields.get(key) != null) context.put(key, fields.get(key));
            }
            context.put("traceId", TraceContext.normalize(context.get("traceId")));
            context.put("event", "business_audit");
            context.put("result", result);
            context.put("reason", reason);
            if (TransactionSynchronizationManager.isActualTransactionActive()
                    && TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        if (status == STATUS_COMMITTED) {
                            context.put("transactionPhase", "local_transaction_committed");
                        } else if (status == STATUS_ROLLED_BACK) {
                            context.put("result", "ROLLED_BACK");
                            context.put("transactionPhase", "local_transaction_rolled_back");
                        } else {
                            context.put("transactionPhase", "local_transaction_unknown");
                        }
                        write(context);
                    }
                });
            } else {
                context.put("transactionPhase", "not_observed");
                write(context);
            }
        } catch (Exception failure) {
            LoggerFactory.getLogger(AuditLogWriter.class).warn("审计记录失败，未改变业务执行结果");
        }
    }

    private void write(Map<String, String> context) {
        try (TraceContext.Scope ignored = TraceContext.open(context)) {
            LoggerFactory.getLogger("bookworm.audit").info("业务操作结果");
        } catch (Exception failure) {
            LoggerFactory.getLogger(AuditLogWriter.class).warn("审计写入失败，未改变业务执行结果");
        }
    }
}
