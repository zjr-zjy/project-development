package com.fjut.jw.teacher.internal.web.dto;

/**
 * 教师列表项(LB-03 脱敏展示):手机号、邮箱脱敏返回;id/collegeId 按 LA-01 契约以字符串返回;
 * collegeName 为 B-12 归属学院名(由 CollegeApi 映射)。
 */
public record TeacherListDto(
        String id,
        String teacherNo,
        String name,
        String gender,
        String title,
        String department,
        String qualification,
        String collegeId,
        String collegeName,
        String phoneMasked,
        String emailMasked,
        String status) {
}
