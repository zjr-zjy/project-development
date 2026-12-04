package com.fjut.jw.enrollment.internal.web.dto;

import java.math.BigDecimal;

/**
 * 学生可选课程列表项(FR-ENR-01)。
 * 以 course 模块开放课程分页为主数据,合并本人已选标记;余量实时来自 course 模块,不落库。
 * Long 主键统一按字符串返回(见 LA-01 接口规范)。
 *
 * @param courseId    课程主键(字符串)
 * @param courseNo    课程编号
 * @param name        课程名称
 * @param credits     学分
 * @param teacherName 任课教师姓名
 * @param category    课程类别
 * @param capacity    选课容量
 * @param remaining   余量
 * @param enrolled    当前学生是否已选该课程(有效"已选"记录)
 */
public record AvailableCourseDto(
        String courseId,
        String courseNo,
        String name,
        BigDecimal credits,
        String teacherName,
        String category,
        Integer capacity,
        Integer remaining,
        boolean enrolled) {
}
