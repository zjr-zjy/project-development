package com.fjut.jw.student.internal.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * 新增学期请求(B-09)。学期码完整学年式(如 2026-2027-1);教学周默认 16、
 * 考试周第 17 周起(须大于教学周数);isCurrent=true 时自动切换唯一当前学期。
 */
public record SemesterCreateRequest(
        @NotBlank @Pattern(regexp = "^[0-9]{4}-[0-9]{4}-[12]$", message = "学期码须为完整学年式,如 2026-2027-1") String semesterCode,
        @NotBlank @Size(max = 100) String name,
        @NotNull LocalDate startDate,
        @NotNull LocalDate endDate,
        @NotNull @Min(1) @Max(30) Integer teachingWeeks,
        @NotNull @Min(1) @Max(31) Integer examStartWeek,
        @Pattern(regexp = "^[0-9]+(\\s*,\\s*[0-9]+)*$", message = "停课周次须为逗号分隔的正整数") String breakWeeks,
        boolean isCurrent) {
}
