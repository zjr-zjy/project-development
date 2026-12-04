package com.fjut.jw.course;

import java.math.BigDecimal;

/**
 * 课程基本信息(C-01 接口桩 DTO,字段即契约)。
 * 供角色 E 成绩录入名单、统计与展示使用。
 *
 * @param courseId    课程主键
 * @param courseNo    课程编号
 * @param name        课程名称
 * @param credits     学分
 * @param semester    学期
 * @param teacherId   任课教师主键
 * @param teacherName 任课教师姓名
 */
public record CourseBasicDto(Long courseId, String courseNo, String name, BigDecimal credits,
                             String semester, Long teacherId, String teacherName) {
}
