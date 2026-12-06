package com.fjut.jw.grade;

import java.math.BigDecimal;
import java.util.List;

/**
 * 课程成绩统计(E-09,公开 DTO,字段即契约,GET /api/grades/statistics/course/{courseId})。
 * 口径:以有效选课名单为准(已退不参与);分数统计仅计"已录入且有分数"的记录;
 * 及格率分母 = 有分数记录数 + 缺考数(首期缺考计入不及格),缓考不计入分母;
 * 分数段(<60、60-69、70-79、80-89、90-100)仅统计有分数记录,ratio 为占有分数记录的比例。
 *
 * @param count        有分数的成绩记录数
 * @param avgScore     平均分,无有分数记录时为 null
 * @param maxScore     最高分,无有分数记录时为 null
 * @param minScore     最低分,无有分数记录时为 null
 * @param passRate     及格率(0~1,四位小数)
 * @param distribution 分数段分布
 */
public record CourseStatisticsDto(
        int count,
        BigDecimal avgScore,
        BigDecimal maxScore,
        BigDecimal minScore,
        BigDecimal passRate,
        List<DistributionBucket> distribution) {

    /**
     * 分数段分布条目。
     *
     * @param range 分数段,如 "<60"、"60-69"、"90-100"
     * @param count 该段有分数记录数
     * @param ratio 占有分数记录的比例(0~1,四位小数)
     */
    public record DistributionBucket(String range, int count, BigDecimal ratio) {
    }
}
