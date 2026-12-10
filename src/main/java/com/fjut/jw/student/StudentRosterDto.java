package com.fjut.jw.student;

/**
 * 学生名册条目(B-10 扩展契约):班级课表(角色 C)与点名册(角色 D)按班级/专业/年级拉取学生集合。
 * 主键对外按 LA-01 契约转 String;不含联系方式(脱敏红线,见 LB-03)。
 */
public record StudentRosterDto(
        String id,
        String studentNo,
        String name,
        String className,
        String major,
        Integer gradeYear) {
}
