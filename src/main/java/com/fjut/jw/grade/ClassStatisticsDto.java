package com.fjut.jw.grade;

import java.math.BigDecimal;

/**
 * 班级成绩统计(E-09,公开 DTO,字段即契约,GET /api/grades/statistics/class)。
 * 口径:按班级 + 学期过滤成绩记录(教师仅限本人课程),每名学生一票:
 * avgScore = 各学生有分数记录平均分的均值;avgGpa = 各学生平均学分绩点的均值
 * (绩点仅计已发布且已录入有分数的课程);passRate 按记录级口径(缺考计不及格、缓考不入分母)。
 *
 * @param studentCount 班级内该学期有成绩记录的学生数
 * @param avgScore     学生平均分的均值,无有分数记录学生时为 null
 * @param avgGpa       学生平均学分绩点的均值,无参与绩点学生时为 null
 * @param passRate     及格率(0~1,四位小数)
 */
public record ClassStatisticsDto(
        int studentCount,
        BigDecimal avgScore,
        BigDecimal avgGpa,
        BigDecimal passRate) {
}
