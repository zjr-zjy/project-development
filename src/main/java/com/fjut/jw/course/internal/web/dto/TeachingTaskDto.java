package com.fjut.jw.course.internal.web.dto;

import java.util.List;

/**
 * 教学任务信息(FR-A2-C07,C-13):教师任教教学班 + 排课明细 + 选课人数;
 * capacity/selectedCount 与 course 表实时一致,排课明细复用课表条目结构。
 */
public record TeachingTaskDto(
        String courseNo,
        String courseName,
        String semester,
        String teachingClassNo,
        Integer capacity,
        Integer selectedCount,
        List<TimetableEntryDto> schedules) {
}
