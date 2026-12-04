package com.fjut.jw.course.internal.web.dto;

import java.math.BigDecimal;

/**
 * 课程选项(FR-CRS-02,C-06):按学期返回,供成绩统计选课与课程选择使用,不含状态等管理字段。
 * id 按 LA-01 契约以字符串返回。
 */
public record CourseOptionDto(
        String id,
        String courseNo,
        String name,
        BigDecimal credits) {
}
