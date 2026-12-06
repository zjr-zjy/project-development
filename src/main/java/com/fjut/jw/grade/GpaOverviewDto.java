package com.fjut.jw.grade;

import java.math.BigDecimal;

/**
 * 学生在校绩点总览(E-08,公开 DTO,字段即契约,GET /api/grades/my/gpa)。
 *
 * @param averageGpa  在校平均学分绩点 = Σ(绩点×学分) ÷ Σ学分,仅统计参与绩点的课程;无参与课程为 null
 * @param totalCredits 参与绩点课程的学分合计
 * @param courseCount  参与绩点的课程数(缺考/缓考/待录入/未发布不计入)
 */
public record GpaOverviewDto(
        BigDecimal averageGpa,
        BigDecimal totalCredits,
        int courseCount) {
}
