package com.fjut.jw.teacher.internal.web.dto;

/**
 * 教师列表项(LB-03 脱敏展示):手机号、邮箱脱敏返回;id 按 LA-01 契约以字符串返回。
 */
public record TeacherListDto(
        String id,
        String teacherNo,
        String name,
        String gender,
        String title,
        String department,
        String qualification,
        String phoneMasked,
        String emailMasked,
        String status) {
}
