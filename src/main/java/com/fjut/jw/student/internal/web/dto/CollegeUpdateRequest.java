package com.fjut.jw.student.internal.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 编辑学院请求(B-09)。学院号与类型不可修改,仅名称可改。
 */
public record CollegeUpdateRequest(@NotBlank @Size(max = 100) String name) {
}
