package com.fjut.jw.student.internal.web.dto;

import java.time.LocalDate;

/**
 * 学生列表/详情项(LB-03 脱敏展示):列表页手机号、邮箱脱敏返回,不提供完整值。
 * id 按 LA-01 契约以字符串返回。
 */
public record StudentListDto(
        String id,
        String studentNo,
        String name,
        String gender,
        String className,
        String major,
        Integer gradeYear,
        String phoneMasked,
        String emailMasked,
        String status,
        LocalDate enrollDate) {
}
