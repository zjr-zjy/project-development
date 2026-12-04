package com.fjut.jw.teacher.internal.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 新增教师请求(FR-TEA-01)。
 * title/qualification/phone/email 可选;新增成功后在同一事务内创建关联账户(用户名=工号)。
 */
public record TeacherCreateRequest(
        @NotBlank @Size(max = 20) String teacherNo,
        @NotBlank @Size(max = 50) String name,
        @NotBlank @Pattern(regexp = "[男女]", message = "性别只能是男或女") String gender,
        @Size(max = 50) String title,
        @NotBlank @Size(max = 100) String department,
        @Size(max = 200) String qualification,
        @Pattern(regexp = "^$|1\\d{10}", message = "手机号格式不正确") String phone,
        @Size(max = 100) String email) {
}
