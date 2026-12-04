package com.fjut.jw.enrollment;

/**
 * 选课名单学生条目(D-01 接口桩 DTO,字段即契约)。
 * 供课程人数展示与成绩模块名单使用,不含手机号等敏感字段。
 *
 * @param enrollmentId 选课记录主键
 * @param studentId    学生主键
 * @param studentNo    学号
 * @param studentName  姓名
 * @param className    班级
 */
public record EnrollmentStudentDto(
        Long enrollmentId,
        Long studentId,
        String studentNo,
        String studentName,
        String className) {
}
