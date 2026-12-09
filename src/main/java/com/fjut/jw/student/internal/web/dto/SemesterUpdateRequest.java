package com.fjut.jw.student.internal.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * 编辑学期请求(B-09)。学期码不可修改,其余配置可改;isCurrent=true 时自动切换唯一当前学期。
 */
public record SemesterUpdateRequest(
        @NotBlank @Size(max = 100) String name,
        @NotNull LocalDate startDate,
        @NotNull LocalDate endDate,
        @NotNull @Min(1) @Max(30) Integer teachingWeeks,
        @NotNull @Min(1) @Max(31) Integer examStartWeek,
        @Pattern(regexp = "^[0-9]+(\\s*,\\s*[0-9]+)*$", message = "停课周次须为逗号分隔的正整数") String breakWeeks,
        boolean isCurrent) {
}
