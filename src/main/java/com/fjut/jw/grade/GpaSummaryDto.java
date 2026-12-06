package com.fjut.jw.grade;

import java.math.BigDecimal;

/**
 * 学生绩点汇总(E-06,公开 DTO)。
 * 口径(任务书 6.5):仅统计"已发布且状态为已录入(有分数)"的课程;缺考/缓考/待录入/未发布不参与。
 *
 * @param totalCredits  参与绩点课程的学分合计
 * @param weightedPoint 课程学分绩点合计 Σ(绩点×学分)
 * @param averagePoint  平均学分绩点 = Σ(绩点×学分) ÷ Σ学分;无参与课程时为 null
 */
public record GpaSummaryDto(
        BigDecimal totalCredits,
        BigDecimal weightedPoint,
        BigDecimal averagePoint) {
}
