package com.fjut.jw.course.internal.web.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 课程详情项(FR-CRS-02):列表字段 + 课程简介与创建/更新时间。
 */
public record CourseDetailDto(
        String id,
        String courseNo,
        String name,
        BigDecimal credits,
        Integer hours,
        String category,
        String semester,
        Integer capacity,
        Integer selectedCount,
        Integer remaining,
        String teacherId,
        String teacherName,
        String status,
        String description,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
