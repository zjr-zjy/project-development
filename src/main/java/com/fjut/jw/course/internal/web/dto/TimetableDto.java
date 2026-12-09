package com.fjut.jw.course.internal.web.dto;

import java.util.List;

/**
 * 课表视图(FR-A2-C06,C-12):学期 + 节次时间映射(C-09) + 排课明细条目;
 * 前端周视图以 sections 为行锚点(行=节次、列=星期),entries 为格子内容。
 */
public record TimetableDto(
        String semester,
        String ownerId,
        String ownerName,
        List<SectionTimeDto> sections,
        List<TimetableEntryDto> entries) {
}
