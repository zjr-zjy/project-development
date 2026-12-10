package com.fjut.jw.student.internal.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * 编辑学生请求(FR-STU-01)。
 * 学号不可修改:DTO 不含 studentNo 字段,请求体即使携带也会被忽略(2002 语义由"忽略"实现)。
 * B-10 起支持学院号/专业号落关联,两编号同给或同缺;缺省时保留原关联不动。
 */
public record StudentUpdateRequest(
        @NotBlank @Size(max = 50) String name,
        @NotBlank @Pattern(regexp = "[男女]", message = "性别只能是男或女") String gender,
        @NotBlank @Size(max = 50) String className,
        @NotBlank @Size(max = 100) String major,
        @NotNull @Min(1900) @Max(2999) Integer gradeYear,
        @Pattern(regexp = "^$|1\\d{10}", message = "手机号格式不正确") String phone,
        @Size(max = 100) String email,
        @NotNull LocalDate enrollDate,
        @Pattern(regexp = "^$|\\d{2}", message = "学院号应为2位数字") String collegeNo,
        @Pattern(regexp = "^$|\\d{4}", message = "专业号应为4位数字") String majorNo) {
}
