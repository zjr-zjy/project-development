package com.fjut.jw.course.internal.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 新增排课请求(FR-A2-C05,C-11):为教学班安排星期/节次/周次/场地。
 * 学期随教学班(course.semester)确定,不在请求中;星期 1~7、节次 1~10 且不超该学期配置节数、
 * 周次表达式 1~教学周数,非法返回 9000/4010;三层冲突校验见 ScheduleService(4008/4009),
 * 学期主数据或节次配置缺失 4012,场地不存在或停用 9000。
 */
public record ScheduleCreateRequest(
        @NotNull Long courseId,
        Integer dayOfWeek,
        Integer sectionStart,
        Integer sectionEnd,
        @NotBlank @Size(max = 100) String weeks,
        @NotBlank @Size(max = 8) String venueId) {
}
