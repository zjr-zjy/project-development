package com.fjut.jw.grade;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 管理员成绩查询条目(E-06,公开 DTO,字段即契约)。
 * 以 grade 表为主数据,经 StudentApi/CourseApi 内存组合学生与课程信息。
 *
 * @param gradeId     成绩主键(字符串序列化)
 * @param studentNo   学号
 * @param studentName 姓名
 * @param className   班级
 * @param courseNo    课程编号
 * @param courseName  课程名称
 * @param credits     学分
 * @param score       百分制成绩,缺考/缓考为 null
 * @param gradePoint  绩点,缺考/缓考为 null
 * @param status      待录入/已录入/缺考/缓考
 * @param publishedAt 发布时间,未发布为 null
 */
public record AdminGradeItemDto(
        String gradeId,
        String studentNo,
        String studentName,
        String className,
        String courseNo,
        String courseName,
        BigDecimal credits,
        BigDecimal score,
        BigDecimal gradePoint,
        String status,
        LocalDateTime publishedAt) {
}
