package com.fjut.jw.course.internal.web.dto;

/**
 * 重算人数结果(FR-CRS-03,C-04):从选课模块重新统计有效选课人数并写回后的实时余量。
 */
public record CourseRecountDto(
        String id,
        Integer selectedCount,
        Integer remaining) {
}
