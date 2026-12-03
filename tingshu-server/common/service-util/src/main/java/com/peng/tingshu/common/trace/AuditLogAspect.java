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

import java.util.Map;

@Aspect
@Order(Ordered.LOWEST_PRECEDENCE - 100)
public class AuditLogAspect {
    private final Environment environment;
    private final AuditLogWriter writer;
    private final SpelExpressionParser parser = new SpelExpressionParser();

    public AuditLogAspect(Environment environment, AuditLogWriter writer) {
        this.environment = environment;
        this.writer = writer;
    }

    @Around("@annotation(audit)")
    public Object record(ProceedingJoinPoint invocation, AuditLog audit) throws Throwable {
        boolean enabled;
        try {
            enabled = environment.getProperty("TRACE_AUDIT_ENABLED", Boolean.class, true);
        } catch (Exception invalidConfiguration) {
            LoggerFactory.getLogger(AuditLogAspect.class).warn("审计配置无效，本次跳过审计并继续业务");
            return invocation.proceed();
        }
        if (!enabled) return invocation.proceed();
        Object output;
        try {
            output = invocation.proceed();
        } catch (Throwable failure) {
            emit(audit, invocation.getArgs(), null, "FAILED", failure.getClass().getSimpleName());
            throw failure;
        }
        String result = output instanceof Result<?> response && !Integer.valueOf(200).equals(response.getCode())
                ? "FAILED" : "RETURNED";
        emit(audit, invocation.getArgs(), output, result, "method_returned_not_proof_of_business_commit");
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
            context.put("action", audit.action());
            context.put("resourceType", audit.resourceType());
            context.put("resourceId", resourceId(audit.resourceId(), arguments, output));
            String actor = resourceId(audit.actorId(), arguments, output);
            if (actor.matches("[0-9]{1,20}")) context.put("userId", actor);
            String amount = expressionValue(audit.amount(), arguments, output);
            if (amount.matches("[0-9]{1,14}(\\.[0-9]{1,4})?")) context.put("amount", amount);
            String decision = expressionValue(audit.decision(), arguments, output);
            if (decision.equals("true") || decision.equals("false")) context.put("decision", decision);
            writer.record(context, result, reason);
        } catch (Exception failure) {
            LoggerFactory.getLogger(AuditLogAspect.class).warn("审计字段提取失败，未改变业务执行结果");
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
