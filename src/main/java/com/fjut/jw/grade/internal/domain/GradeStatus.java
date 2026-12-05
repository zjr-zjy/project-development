package com.fjut.jw.grade.internal.domain;

/**
 * 成绩状态(grade 模块内部,角色 E)。
 * 取值与 V6001 的 ck_grade_status CHECK 约束一致:待录入/已录入/缺考/缓考;
 * 无"已发布"值:发布口径(经管理员确认)以 published_at 字段标记,状态保留原值不流转;
 * 缺考/缓考由教师显式标记,必须有成绩记录但不参与绩点。
 */
public enum GradeStatus {

    PENDING("待录入"),
    ENTERED("已录入"),
    ABSENT("缺考"),
    DEFERRED("缓考");

    /** 数据库中使用的中文状态值 */
    private final String label;

    GradeStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /**
     * 按中文状态值解析;非字典值返回 null。
     */
    public static GradeStatus fromLabel(String label) {
        for (GradeStatus status : values()) {
            if (status.label.equals(label)) {
                return status;
            }
        }
        return null;
    }
}
