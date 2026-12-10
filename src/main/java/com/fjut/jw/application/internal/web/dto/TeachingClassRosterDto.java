package com.fjut.jw.application.internal.web.dto;

import java.util.List;

/**
 * 点名册(D-12):教学班信息 + 有效选课名单,供前端点名册打印视图(D-13)。
 * 名单仅含学号/姓名/班级,不含手机号等敏感字段;选课人数以名单条数为准(仅"已选")。
 */
public record TeachingClassRosterDto(
        Long courseId,
        String courseNo,
        String courseName,
        String semester,
        String teacherName,
        List<RosterStudentDto> students
) {
}
