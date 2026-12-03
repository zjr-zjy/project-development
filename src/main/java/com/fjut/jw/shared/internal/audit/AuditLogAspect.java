package com.fjut.jw.shared.internal.audit;

import com.fjut.jw.shared.audit.AuditApi;
import com.fjut.jw.shared.audit.AuditCommand;
import com.fjut.jw.shared.audit.Audited;
import com.fjut.jw.shared.security.CurrentUserService;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.aop.support.AopUtils;
import org.springframework.context.expression.MethodBasedEvaluationContext;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.core.annotation.Order;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.lang.reflect.Method;

/**
 * 审计切面:拦截 @Audited 方法,记录成功/失败、操作人、对象与来源 IP。
 * 审计写入走 AuditApi 的独立事务,失败不影响主业务。
 */
@Aspect
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class AuditLogAspect {

    private static final int MAX_DETAIL = 500;

    private final AuditApi auditApi;
    private final CurrentUserService currentUserService;
    private final ExpressionParser expressionParser = new SpelExpressionParser();

    public AuditLogAspect(AuditApi auditApi, CurrentUserService currentUserService) {
        this.auditApi = auditApi;
        this.currentUserService = currentUserService;
    }

    @Around("@annotation(com.fjut.jw.shared.audit.Audited)")
    public Object around(ProceedingJoinPoint joinPoint) throws Throwable {
        Audited audited = resolveAnnotation(joinPoint);
        if (audited == null) {
            return joinPoint.proceed();
        }
        try {
            Object result = joinPoint.proceed();
            record(joinPoint, audited, "SUCCESS", null);
            return result;
        } catch (Throwable throwable) {
            record(joinPoint, audited, "FAIL", throwable.getMessage());
            throw throwable;
        }
    }

    private Audited resolveAnnotation(ProceedingJoinPoint joinPoint) {
        Method method = ((MethodSignature) joinPoint.getSignature()).getMethod();
        Audited audited = AnnotationUtils.findAnnotation(method, Audited.class);
        if (audited == null) {
            Method specific = AopUtils.getMostSpecificMethod(method, joinPoint.getTarget().getClass());
            audited = AnnotationUtils.findAnnotation(specific, Audited.class);
        }
        return audited;
    }

    private void record(ProceedingJoinPoint joinPoint, Audited audited, String result, String detail) {
        Long operatorId = null;
        try {
            operatorId = currentUserService.currentUser().userId();
        } catch (Exception ignored) {
            // 未登录或会话失效时操作人为空
        }
        auditApi.record(new AuditCommand(
                operatorId,
                audited.action(),
                emptyToNull(audited.objectType()),
                resolveObjectId(joinPoint, audited.objectId()),
                result,
                truncate(detail),
                currentIp()));
    }

    private Long resolveObjectId(ProceedingJoinPoint joinPoint, String expression) {
        if (expression == null || expression.isBlank()) {
            return null;
        }
        try {
            Method method = ((MethodSignature) joinPoint.getSignature()).getMethod();
            var context = new MethodBasedEvaluationContext(
                    joinPoint.getTarget(), method, joinPoint.getArgs(), new DefaultParameterNameDiscoverer());
            Object value = expressionParser.parseExpression(expression).getValue(context);
            return value instanceof Number number ? number.longValue() : null;
        } catch (Exception e) {
            return null;
        }
    }

    private String currentIp() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servletAttributes) {
            return servletAttributes.getRequest().getRemoteAddr();
        }
        return null;
    }

    private String emptyToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() > MAX_DETAIL ? value.substring(0, MAX_DETAIL) : value;
    }
}
