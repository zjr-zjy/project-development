package com.fjut.jw.teacher.internal.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 编辑教师请求(FR-TEA-01,B-12 归属增强)。
 * 工号不可修改:DTO 不含 teacherNo 字段,请求体即使携带也会被忽略(3002 语义由"忽略"实现);
 * collegeId 可选:提供时校验存在并更新归属,department 同步为学院名。
 */
public record TeacherUpdateRequest(
        @NotBlank @Size(max = 50) String name,
        @NotBlank @Pattern(regexp = "[男女]", message = "性别只能是男或女") String gender,
        @Size(max = 50) String title,
        Long collegeId,
        @Size(max = 200) String qualification,
        @Pattern(regexp = "^$|1\\d{10}", message = "手机号格式不正确") String phone,
        @Size(max = 100) String email) {
}
