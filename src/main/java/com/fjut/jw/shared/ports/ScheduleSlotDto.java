package com.fjut.jw.shared.ports;

/**
 * 排课时间槽(C-12):SchedulePort 的参数载体,字段语义与 course_schedule 一致
 * (星期 1~7、节次 1~10、周次表达式、场地编号);冲突校验由 course 模块复用 C-11 三层判定。
 */
public record ScheduleSlotDto(
        Integer dayOfWeek,
        Integer sectionStart,
        Integer sectionEnd,
        String weeks,
        String venueId) {
}
