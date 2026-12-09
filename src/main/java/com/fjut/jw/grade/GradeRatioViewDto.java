package com.fjut.jw.grade;

import java.math.BigDecimal;

/**
 * 成绩比例视图(E-11,GradeRatioApi 契约)。
 * courseNo 为 null 表示默认模板视图;fromDefault=true 表示该课程未配置比例,兜底自 'DEFAULT' 哨兵行。
 *
 * @param courseNo         课程号(默认模板视图为 null)
 * @param homeworkWeight   作业权重
 * @param routineWeight    平时权重
 * @param experimentWeight 实验权重
 * @param finalWeight      期末权重
 * @param locked           是否已随该课程成绩首次发布锁定(6010)
 * @param fromDefault      是否兜底自学校默认模板
 */
public record GradeRatioViewDto(String courseNo, BigDecimal homeworkWeight, BigDecimal routineWeight,
                                BigDecimal experimentWeight, BigDecimal finalWeight,
                                boolean locked, boolean fromDefault) {
}
