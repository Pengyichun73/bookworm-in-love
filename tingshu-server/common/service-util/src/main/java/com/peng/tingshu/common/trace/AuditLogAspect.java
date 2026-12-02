package com.peng.tingshu.common.trace;

import com.peng.tingshu.common.result.Result;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.SimpleEvaluationContext;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Map;

@Aspect
@Order(Ordered.LOWEST_PRECEDENCE - 100)
public class AuditLogAspect {
    private final Environment environment;
    private final SpelExpressionParser parser = new SpelExpressionParser();

    public AuditLogAspect(Environment environment) { this.environment = environment; }

    @Around("@annotation(audit)")
    public Object record(ProceedingJoinPoint invocation, AuditLog audit) throws Throwable {
        if (!environment.getProperty("TRACE_AUDIT_ENABLED", Boolean.class, true)) return invocation.proceed();
        Object output;
        try {
            output = invocation.proceed();
        } catch (Throwable failure) {
            emit(audit, invocation.getArgs(), null, "FAILED", failure.getClass().getSimpleName());
            throw failure;
        }
        String result = output instanceof Result<?> response && !Integer.valueOf(200).equals(response.getCode())
                ? "FAILED" : "RETURNED";
        if (TransactionSynchronizationManager.isActualTransactionActive()
                && TransactionSynchronizationManager.isSynchronizationActive()) {
            Map<String, String> context = TraceContext.snapshot();
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    try (TraceContext.Scope ignored = TraceContext.open(context)) {
                        emit(audit, invocation.getArgs(), output, status == STATUS_COMMITTED ? result : "ROLLED_BACK",
                                status == STATUS_COMMITTED ? "local_transaction_committed" : "local_transaction_rolled_back");
                    }
                }
            });
        } else {
            emit(audit, invocation.getArgs(), output, result, "method_returned_not_proof_of_business_commit");
        }
        return output;
    }

    private void emit(AuditLog audit, Object[] arguments, Object output, String result, String reason) {
        try {
            Map<String, String> context = TraceContext.snapshot();
            var requestAttributes = org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
            if (requestAttributes instanceof org.springframework.web.context.request.ServletRequestAttributes servlet) {
                Object userId = servlet.getRequest().getAttribute("trace.userId");
                if (userId != null) context.put("userId", userId.toString());
            }
            context.put("traceId", TraceContext.normalize(context.get("traceId")));
            context.put("event", "business_audit");
            context.put("action", audit.action());
            context.put("resourceType", audit.resourceType());
            context.put("resourceId", resourceId(audit.resourceId(), arguments, output));
            String actor = resourceId(audit.actorId(), arguments, output);
            if (actor.matches("[0-9]{1,20}")) context.put("userId", actor);
            String amount = expressionValue(audit.amount(), arguments, output);
            if (amount.matches("[0-9]{1,14}(\\.[0-9]{1,4})?")) context.put("amount", amount);
            String decision = expressionValue(audit.decision(), arguments, output);
            if (decision.equals("true") || decision.equals("false")) context.put("decision", decision);
            context.put("result", result);
            context.put("reason", reason);
            try (TraceContext.Scope ignored = TraceContext.open(context)) {
                LoggerFactory.getLogger("bookworm.audit").info("业务操作结果");
            }
        } catch (Exception failure) {
            LoggerFactory.getLogger("bookworm.audit.failure").warn("审计记录失败 action={}", audit.action());
        }
    }

    private String resourceId(String expression, Object[] arguments, Object output) {
        String id = expressionValue(expression, arguments, output);
        return id.matches("[a-zA-Z0-9_-]{1,64}") ? id : "";
    }

    private String expressionValue(String expression, Object[] arguments, Object output) {
        if (expression.isBlank()) return "";
        try {
            var context = SimpleEvaluationContext.forReadOnlyDataBinding().build();
            for (int index = 0; index < arguments.length; index++) context.setVariable("p" + index, arguments[index]);
            context.setVariable("result", output);
            Object value = parser.parseExpression(expression).getValue(context);
            return value == null ? "" : value.toString();
        } catch (Exception invalidExpression) {
            return "";
        }
    }
}
