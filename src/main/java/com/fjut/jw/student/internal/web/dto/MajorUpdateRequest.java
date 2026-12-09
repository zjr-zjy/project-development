package com.fjut.jw.student.internal.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 编辑专业请求(B-09)。专业号与所属学院不可修改,仅名称与教育部代码可改。
 */
public record MajorUpdateRequest(
        @NotBlank @Size(max = 100) String name,
        @NotBlank @Pattern(regexp = "^[0-9]{6}[KT]?$", message = "教育部代码须为 6 位数字,可带 K/T 后缀") String moeCode) {
}
