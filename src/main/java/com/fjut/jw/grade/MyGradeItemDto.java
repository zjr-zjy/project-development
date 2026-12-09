package com.fjut.jw.grade;

import java.math.BigDecimal;

/**
 * 学生本人单条成绩条目(E-06,公开 DTO,字段即契约;E-14 分项扩展)。
 * 仅含已发布成绩(published_at 非空);缺考/缓考状态保留原值,成绩与绩点为 null。
 * 四分项仅分项模式录入后非空,单列总分模式/缺考/缓考下为 null。
 *
 * @param courseNo         课程编号
 * @param courseName       课程名称
 * @param credits          学分
 * @param score            百分制成绩,缺考/缓考为 null
 * @param gradePoint       绩点,缺考/缓考为 null
 * @param status           已录入/缺考/缓考(发布后状态保留原值)
 * @param semester         学期
 * @param homeworkScore    作业分项 0~100,可空(E-14)
 * @param routineScore     平时分项 0~100,可空(E-14)
 * @param experimentScore  实验分项 0~100,可空(E-14)
 * @param finalScore       期末分项 0~100,可空(E-14)
 */
public record MyGradeItemDto(
        String courseNo,
        String courseName,
        BigDecimal credits,
        BigDecimal score,
        BigDecimal gradePoint,
        String status,
        String semester,
        BigDecimal homeworkScore,
        BigDecimal routineScore,
        BigDecimal experimentScore,
        BigDecimal finalScore) {
}
