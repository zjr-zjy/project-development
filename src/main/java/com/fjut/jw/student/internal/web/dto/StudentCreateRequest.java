package com.fjut.jw.student.internal.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * 新增学生请求(FR-STU-01)。
 * 新增成功后在同一事务内调用 AccountApi.createLinkedAccount 创建关联账户(用户名=学号)。
 */
public record StudentCreateRequest(
        @NotBlank @Size(max = 20) String studentNo,
        @NotBlank @Size(max = 50) String name,
        @NotBlank @Pattern(regexp = "[男女]", message = "性别只能是男或女") String gender,
        @NotBlank @Size(max = 50) String className,
        @NotBlank @Size(max = 100) String major,
        @NotNull @Min(1900) @Max(2999) Integer gradeYear,
        @Pattern(regexp = "^$|1\\d{10}", message = "手机号格式不正确") String phone,
        @Size(max = 100) String email,
        @NotNull LocalDate enrollDate) {
}
