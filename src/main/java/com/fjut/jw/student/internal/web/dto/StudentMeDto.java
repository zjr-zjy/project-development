package com.fjut.jw.student.internal.web.dto;

import java.time.LocalDate;

/**
 * 学生本人档案(FR-STU 查询,B-08):本人可见完整手机号/邮箱;id 按 LA-01 契约为字符串。
 */
public record StudentMeDto(
        String id,
        String studentNo,
        String name,
        String gender,
        String className,
        String major,
        Integer gradeYear,
        String phone,
        String email,
        String status,
        LocalDate enrollDate) {
}
