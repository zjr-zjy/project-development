package com.fjut.jw.teacher;

/**
 * 教师候选项(B-01 接口桩 DTO,字段即契约)。
 * 仅返回在职教师,不含联系方式等敏感字段。
 *
 * @param id         教师主键
 * @param teacherNo  工号
 * @param name       姓名
 * @param department 所属院系
 */
public record TeacherOptionDto(Long id, String teacherNo, String name, String department) {
}
