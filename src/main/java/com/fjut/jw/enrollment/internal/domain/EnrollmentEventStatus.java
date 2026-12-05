package com.fjut.jw.enrollment.internal.domain;

/**
 * 选课事件投递状态(D-06):待处理/成功/失败。
 * 与 V5002 的 ck_enrollment_event_status CHECK 约束一致;实体存中文状态值。
 */
public enum EnrollmentEventStatus {

    PENDING("待处理"),
    SUCCESS("成功"),
    FAILED("失败");

    /** 数据库中使用的中文状态值 */
    private final String label;

    EnrollmentEventStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
