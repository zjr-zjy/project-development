package com.fjut.jw.course.internal.domain;

import java.util.Map;
import java.util.Set;

/**
 * 课程状态机(C-03):待开放/开放选课/已截止/已结课/停用。
 * 流转矩阵:待开放 → 开放选课/停用;开放选课 → 已截止/停用;已截止 → 开放选课/已结课/停用;
 * 已结课 → 停用;停用 → 待开放。非法流转返回 4003;
 * 重新开放选课("开放选课"目标)要求任课教师在职,否则 4004(教师停用后课程需改派才能重新开放)。
 * 状态与 V4001 的 ck_course_status CHECK 约束一致。
 */
public enum CourseStatus {

    PENDING("待开放"),
    OPEN("开放选课"),
    CLOSED("已截止"),
    FINISHED("已结课"),
    DISABLED("停用");

    /** 数据库与接口中使用的中文状态值 */
    private final String label;

    /** 允许流转的目标状态矩阵 */
    private static final Map<CourseStatus, Set<CourseStatus>> TRANSITIONS = Map.of(
            PENDING, Set.of(OPEN, DISABLED),
            OPEN, Set.of(CLOSED, DISABLED),
            CLOSED, Set.of(OPEN, FINISHED, DISABLED),
            FINISHED, Set.of(DISABLED),
            DISABLED, Set.of(PENDING));

    CourseStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /**
     * 按中文状态值解析;非字典值返回 null,由调用方按参数校验失败处理。
     */
    public static CourseStatus fromLabel(String label) {
        for (CourseStatus status : values()) {
            if (status.label.equals(label)) {
                return status;
            }
        }
        return null;
    }

    /**
     * 当前状态是否允许流转到目标状态。
     */
    public boolean canTransitionTo(CourseStatus target) {
        return TRANSITIONS.get(this).contains(target);
    }
}
