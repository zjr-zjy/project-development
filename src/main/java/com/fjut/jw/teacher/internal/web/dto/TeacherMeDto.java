package com.fjut.jw.teacher.internal.web.dto;

/**
 * 教师本人档案(FR-TEA 查询,B-08):本人可见完整手机号/邮箱;id 按 LA-01 契约为字符串;
 * collegeName 为 B-12 归属学院名(由 CollegeApi 映射)。
 */
public record TeacherMeDto(
        String id,
        String teacherNo,
        String name,
        String gender,
        String title,
        String department,
        String qualification,
        String collegeName,
        String phone,
        String email,
        String status) {
}
