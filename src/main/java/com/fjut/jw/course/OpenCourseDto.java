package com.fjut.jw.course;

import java.math.BigDecimal;

/**
 * 开放选课课程分页项(C-01 接口桩 DTO,字段即契约)。
 * 供角色 D 组装学生可选课程列表;余量实时计算,不落库。
 *
 * @param courseId    课程主键
 * @param courseNo    课程编号
 * @param name        课程名称
 * @param credits     学分
 * @param semester    学期
 * @param teacherId   任课教师主键
 * @param teacherName 任课教师姓名
 * @param category    课程类别:必修/选修/限选
 * @param capacity    选课容量
 * @param remaining   余量 = capacity - selected_count
 */
public record OpenCourseDto(Long courseId, String courseNo, String name, BigDecimal credits,
                            String semester, Long teacherId, String teacherName,
                            String category, Integer capacity, Integer remaining) {
}
