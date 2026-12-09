package com.fjut.jw.course.internal.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 编辑排课请求(FR-A2-C05,C-11):仅星期/节次/周次/场地可改;
 * 教学班(courseId)与学期随行确定,不在请求中,即使携带也无对应字段;冲突判定排除自身行。
 */
public record ScheduleUpdateRequest(
        @NotNull Integer dayOfWeek,
        @NotNull Integer sectionStart,
        @NotNull Integer sectionEnd,
        @NotBlank @Size(max = 100) String weeks,
        @NotBlank @Size(max = 8) String venueId) {
}
