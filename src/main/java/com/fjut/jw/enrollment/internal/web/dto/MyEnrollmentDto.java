package com.fjut.jw.enrollment.internal.web.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 学生"我的选课"列表项(FR-ENR-04):本人当前学期的有效选课结果与课程信息。
 * 仅返回 status='已选' 记录;Long 主键统一按字符串返回(见 LA-01 接口规范)。
 *
 * @param enrollmentId 选课记录主键(字符串)
 * @param courseId      课程主键(字符串)
 * @param courseNo      课程编号
 * @param name          课程名称
 * @param credits       学分
 * @param teacherName   任课教师姓名
 * @param semester      开课学期
 * @param enrollTime    最近一次选课时间
 * @param status        选课状态(已选)
 */
public record MyEnrollmentDto(
        String enrollmentId,
        String courseId,
        String courseNo,
        String name,
        BigDecimal credits,
        String teacherName,
        String semester,
        LocalDateTime enrollTime,
        String status) {
}
