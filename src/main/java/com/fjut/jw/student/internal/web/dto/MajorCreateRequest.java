package com.fjut.jw.student.internal.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 新增专业请求(B-09)。专业号 4 位数字且前两位须与所属学院号一致;
 * moe_code 为教育部代码(6 位数字,可带 K/T 后缀)。
 */
public record MajorCreateRequest(
        @NotBlank @Pattern(regexp = "^[0-9]{4}$", message = "专业号须为 4 位数字") String majorNo,
        @NotBlank @Size(max = 100) String name,
        @NotBlank @Pattern(regexp = "^[0-9]{6}[KT]?$", message = "教育部代码须为 6 位数字,可带 K/T 后缀") String moeCode,
        @NotNull Long collegeId) {
}
