package com.fjut.jw.course.internal.web.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * 学期配置详情(C-09):节次时间映射 + 学期主数据合并视图,一次返回课表渲染(C-12/C-13/前端)
 * 所需的起止日期、教学周数、考试周起始、停课周次、当前学期标志与各节起止时间。
 * 配置行或学期主数据任一缺失返回 4012(引导先维护学期主数据)。
 */
public record SemesterConfigDetailDto(Long id, String semesterCode, String name,
                                      LocalDate startDate, LocalDate endDate,
                                      int teachingWeeks, int examStartWeek,
                                      String breakWeeks, boolean current,
                                      List<SectionTimeDto> sections) {
}
