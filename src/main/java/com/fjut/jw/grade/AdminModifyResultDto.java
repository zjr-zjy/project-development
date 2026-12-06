package com.fjut.jw.grade;

import java.math.BigDecimal;

/**
 * 管理员修改已发布成绩结果(E-07,公开 DTO,字段即契约)。
 * 修改前后成绩与重算后的绩点,前端据此确认展示。
 *
 * @param gradeId   成绩主键(字符串序列化)
 * @param oldScore  修改前成绩
 * @param newScore  修改后成绩,改为缺考/缓考时为 null
 * @param gradePoint 重算后的绩点,缺考/缓考为 null
 */
public record AdminModifyResultDto(
        String gradeId,
        BigDecimal oldScore,
        BigDecimal newScore,
        BigDecimal gradePoint) {
}
