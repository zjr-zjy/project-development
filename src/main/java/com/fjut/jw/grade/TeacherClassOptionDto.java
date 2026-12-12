package com.fjut.jw.grade;

/**
 * 教师任课班级选项(E-16 走查拍板):班级×学期组合,供管理员班级统计检索下拉。
 * 班级取自该教师课程在修学生的学籍班级,学期取课程学期;均为去重组合。
 */
public record TeacherClassOptionDto(String className, String semester) {
}
