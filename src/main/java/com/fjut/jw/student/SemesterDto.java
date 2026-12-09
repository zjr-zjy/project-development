package com.fjut.jw.student;

import java.time.LocalDate;

/**
 * 学期主数据(B-09 公开 DTO,字段即契约)。
 *
 * @param id            主键(字符串,LA-01 契约)
 * @param semesterCode  学期码,完整学年式,如 2026-2027-1
 * @param name          学期名称
 * @param startDate     起始日期
 * @param endDate       结束日期
 * @param teachingWeeks 教学周数(默认 16)
 * @param examStartWeek 考试周起始周次(默认 17)
 * @param breakWeeks    停课周次,逗号分隔,可为 null
 * @param current       是否当前学期
 */
public record SemesterDto(String id, String semesterCode, String name,
                          LocalDate startDate, LocalDate endDate,
                          int teachingWeeks, int examStartWeek,
                          String breakWeeks, boolean current) {
}
