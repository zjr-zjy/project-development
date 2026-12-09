package com.fjut.jw.course.internal.web.dto;

/**
 * 排课项(FR-A2-C05,C-11):教学班锚点 + 时间槽 + 场地,组合课程编号/名称/教师/场地名称供管理展示;
 * 三视角课表(C-12)以本数据域为数据源。id/courseId 按 LA-01 契约以字符串返回。
 */
public record ScheduleDto(
        String id,
        String courseId,
        String courseNo,
        String courseName,
        String teacherName,
        String semester,
        Integer dayOfWeek,
        Integer sectionStart,
        Integer sectionEnd,
        String weeks,
        String venueId,
        String venueName) {
}
