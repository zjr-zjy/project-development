package com.fjut.jw.course.internal.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * 编辑课程请求(FR-CRS-01)。
 * 课程编号与学期不可修改:courseNo/semester 不在请求中,即使携带也忽略;
 * 容量不得低于已选人数的下限校验由 C-04 提供(4002)。
 */
public record CourseUpdateRequest(
        @NotBlank @Size(max = 100) String name,
        @NotNull BigDecimal credits,
        @NotNull @Positive Integer hours,
        @NotBlank @Size(max = 20) String category,
        @NotNull @Positive Integer capacity,
        @NotNull Long teacherId,
        @Size(max = 2000) String description) {
}
