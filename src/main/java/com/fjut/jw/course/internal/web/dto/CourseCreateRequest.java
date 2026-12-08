package com.fjut.jw.course.internal.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * 新增课程请求(FR-CRS-01)。
 * 初始状态为待开放;学分 0.5~10 与学时正整数的范围校验在服务层返回 4005
 * (M3 审查修复:hours 不加 @Positive,避免 Bean Validation 先返回 9000 而令 4005 不可达);
 * 容量为正整数,非法值由 @Positive 返回 9000;任课教师可用性校验在服务层返回 4004;
 * 唯一键"课程编号 + 学期"冲突返回 4001。
 */
public record CourseCreateRequest(
        @NotBlank @Size(max = 20) String courseNo,
        @NotBlank @Size(max = 100) String name,
        @NotNull BigDecimal credits,
        @NotNull Integer hours,
        @NotBlank @Size(max = 20) String category,
        @NotBlank @Size(max = 20) String semester,
        @NotNull @Positive Integer capacity,
        @NotNull Long teacherId,
        @Size(max = 2000) String description) {
}
