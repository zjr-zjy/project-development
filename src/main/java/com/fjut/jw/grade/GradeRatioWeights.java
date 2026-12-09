package com.fjut.jw.grade;

import java.math.BigDecimal;

/**
 * 成绩比例权重载体(E-11,GradeRatioApi 契约)。
 * 四权重均 0~100,合计必须等于 100(应用层 6013 校验),实验权重可为 0(无实验环节课程)。
 *
 * @param homeworkWeight   作业权重
 * @param routineWeight    平时权重
 * @param experimentWeight 实验权重
 * @param finalWeight      期末权重
 */
public record GradeRatioWeights(BigDecimal homeworkWeight, BigDecimal routineWeight,
                                BigDecimal experimentWeight, BigDecimal finalWeight) {
}
