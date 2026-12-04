package com.fjut.jw.teacher.internal.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 编辑教师请求(FR-TEA-01)。
 * 工号不可修改:DTO 不含 teacherNo 字段,请求体即使携带也会被忽略(3002 语义由"忽略"实现)。
 */
public record TeacherUpdateRequest(
        @NotBlank @Size(max = 50) String name,
        @NotBlank @Pattern(regexp = "[男女]", message = "性别只能是男或女") String gender,
        @Size(max = 50) String title,
        @NotBlank @Size(max = 100) String department,
        @Size(max = 200) String qualification,
        @Pattern(regexp = "^$|1\\d{10}", message = "手机号格式不正确") String phone,
        @Size(max = 100) String email) {
}
