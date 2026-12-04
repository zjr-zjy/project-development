package com.fjut.jw.teacher;

/**
 * 教师基本信息(B-01 接口桩 DTO,字段即契约)。
 *
 * @param teacherNo  工号
 * @param name       姓名
 * @param department 所属院系
 */
public record TeacherBasicDto(String teacherNo, String name, String department) {
}
