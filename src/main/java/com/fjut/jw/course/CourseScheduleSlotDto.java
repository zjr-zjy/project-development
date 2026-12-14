package com.fjut.jw.course;

import java.util.Set;

/**
 * 排课时段公开 DTO(二期验收走查加固,字段即契约)。
 * 供角色 D 选课事务做时间冲突与教室占用冲突校验;weeks 为解析后的周次集合
 * (如 "1-8,10-16" → {1..8,10..16}),解析失败或为空的排课行按空集合返回,
 * 调用方对空集合按"不与任何周次重叠"处理。
 *
 * @param courseId     教学班锚点(course.id)
 * @param semester     学期码
 * @param dayOfWeek    星期 1~7(周一~周日)
 * @param sectionStart 起始节次 1~10
 * @param sectionEnd   结束节次 1~10
 * @param weeks        周次集合(已解析)
 * @param weeksText    周次表达式原文(如 "1-8,10-16"),供冲突提示展示
 * @param venueId      场地编号
 */
public record CourseScheduleSlotDto(Long courseId, String semester, Integer dayOfWeek,
                                    Integer sectionStart, Integer sectionEnd,
                                    Set<Integer> weeks, String weeksText, String venueId) {
}
