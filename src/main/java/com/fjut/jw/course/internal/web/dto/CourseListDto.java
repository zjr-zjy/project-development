package com.fjut.jw.course.internal.web.dto;

import java.math.BigDecimal;

/**
 * 课程列表项(FR-CRS-02):含容量/已选/余量,余量为实时计算结果不落库。
 * id 按 LA-01 契约以字符串返回。
 * C-10 扩展:teachingClassNo/collegeId/majorId 为开课时生成的教学班信息,一期存量课程为 null。
 */
public record CourseListDto(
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
        String teachingClassNo,
        String collegeId,
        String majorId) {
}
