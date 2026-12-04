package com.fjut.jw.course;

/**
 * 开放课程查询条件(C-01 接口桩 DTO,字段即契约)。
 * 各条件为可选过滤项,均为 null 时返回全部"开放选课"课程。
 *
 * @param keyword     课程名称/编号模糊匹配
 * @param teacherName 任课教师姓名模糊匹配
 * @param category    课程类别精确匹配:必修/选修/限选
 * @param semester    学期精确匹配,如 2026-2027-1
 */
public record OpenCourseQuery(String keyword, String teacherName, String category, String semester) {
}
