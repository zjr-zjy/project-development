package com.fjut.jw.shared.audit;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 审计埋点注解:标注在 Controller 方法上,由 AuditLogAspect 自动记录成功/失败。
 * 业务细节较多(如登录失败次数)时仍可直接调用 AuditApi.record 写入。
 *
 * 示例:
 * <pre>
 * &#64;Audited(action = "ACCOUNT_DISABLE", objectType = "USER_ACCOUNT", objectId = "#id")
 * </pre>
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Audited {

    /** 动作编码,如 ACCOUNT_CREATE、GRADE_UPDATE */
    String action();

    /** 操作对象类型,如 USER_ACCOUNT、GRADE */
    String objectType() default "";

    /** 对象主键的 SpEL 表达式(取方法参数),如 "#id";为空则记 null */
    String objectId() default "";
}
