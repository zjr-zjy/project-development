package com.fjut.jw.course.internal.web.dto;

/**
 * 课表条目(C-12):教学班的一次排课安排,组合课程编号/名称/教师/场地供三视角展示;
 * id 按 LA-01 契约以字符串返回。
 */
public record TimetableEntryDto(
        String scheduleId,
        String courseId,
        String courseNo,
        String courseName,
        String teacherName,
        String venueId,
        String venueName,
        Integer dayOfWeek,
        Integer sectionStart,
        Integer sectionEnd,
        String weeks) {
}
