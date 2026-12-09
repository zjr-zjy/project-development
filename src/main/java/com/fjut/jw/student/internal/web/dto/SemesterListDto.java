package com.fjut.jw.student.internal.web.dto;

import java.time.LocalDate;

/**
 * 学期列表/详情项(B-09)。按 LA-01 契约,Long 型主键以字符串返回。
 */
public record SemesterListDto(String id, String semesterCode, String name,
                              LocalDate startDate, LocalDate endDate,
                              int teachingWeeks, int examStartWeek,
                              String breakWeeks, boolean current) {
}
