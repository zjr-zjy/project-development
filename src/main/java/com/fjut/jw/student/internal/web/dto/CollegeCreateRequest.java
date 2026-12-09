package com.fjut.jw.student.internal.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 新增学院请求(B-09)。学院号两位数字,全校唯一;type 缺省为"学院"。
 */
public record CollegeCreateRequest(
        @NotBlank @Pattern(regexp = "^[0-9]{2}$", message = "学院号须为两位数字") String collegeNo,
        @NotBlank @Size(max = 100) String name,
        @Pattern(regexp = "学院|教务处", message = "类型仅允许 学院/教务处") String type) {
}
