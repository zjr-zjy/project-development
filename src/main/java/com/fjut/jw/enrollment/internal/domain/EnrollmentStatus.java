package com.fjut.jw.enrollment.internal.domain;

/**
 * 选课状态(D-01 契约):已选/已退。
 * 有效记录为"已选";退课不物理删除,状态置为"已退"并记录退课时间;
 * 重新选课复用原记录恢复为"已选",由 (student_id, course_id) 唯一约束兜底;
 * 状态与 V5001 的 ck_enrollment_status CHECK 约束一致。
 */
public enum EnrollmentStatus {

    ENROLLED("已选"),
    DROPPED("已退");

    /** 数据库中使用的中文状态值 */
    private final String label;

    EnrollmentStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /**
     * 按中文状态值解析;非字典值返回 null。
     */
    public static EnrollmentStatus fromLabel(String label) {
        for (EnrollmentStatus status : values()) {
            if (status.label.equals(label)) {
                return status;
            }
        }
        return null;
    }
}
