package com.fjut.jw.application.internal.web.dto;

/**
 * 点名册学生条目(D-12):字段语义与一期选课名单一致(enrollment 模块公开 DTO 转换而来)。
 */
public record RosterStudentDto(
        String studentNo,
        String studentName,
        String className
) {
}
