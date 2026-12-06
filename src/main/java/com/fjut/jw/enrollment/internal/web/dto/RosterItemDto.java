package com.fjut.jw.enrollment.internal.web.dto;

import java.time.LocalDateTime;

/**
 * 课程选课名单条目(FR-ENR-05,教师/管理员)。
 * 学生标识与基本信息经 StudentApi 组合,不含手机号等敏感字段(见敏感字段脱敏展示规范)。
 *
 * @param enrollmentId 选课记录主键(字符串)
 * @param studentId    学生主键(字符串)
 * @param studentNo    学号
 * @param studentName  姓名
 * @param className    班级
 * @param enrollTime   选课时间
 */
public record RosterItemDto(
        String enrollmentId,
        String studentId,
        String studentNo,
        String studentName,
        String className,
        LocalDateTime enrollTime) {
}
