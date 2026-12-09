package com.fjut.jw.grade;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 管理员成绩查询条目(E-06/E-10,公开 DTO,字段即契约;E-14 分项扩展)。
 * 以 grade 表为主数据,经 StudentApi/CourseApi 内存组合学生与课程信息;
 * semester/updatedAt 为 E-10 实现补充:页面展示学期,并为 PATCH admin-modify 提供乐观锁版本;
 * 四分项仅分项模式录入后非空,单列总分模式/缺考/缓考下为 null。
 *
 * @param gradeId          成绩主键(字符串序列化)
 * @param studentNo        学号
 * @param studentName      姓名
 * @param className        班级
 * @param courseNo         课程编号
 * @param courseName       课程名称
 * @param credits          学分
 * @param score            百分制成绩,缺考/缓考为 null
 * @param gradePoint       绩点,缺考/缓考为 null
 * @param status           待录入/已录入/缺考/缓考
 * @param publishedAt      发布时间,未发布为 null
 * @param semester         课程学期(来自 CourseApi)
 * @param updatedAt        最近更新时间,供管理员修改的乐观锁版本
 * @param homeworkScore    作业分项 0~100,可空(E-14)
 * @param routineScore     平时分项 0~100,可空(E-14)
 * @param experimentScore  实验分项 0~100,可空(E-14)
 * @param finalScore       期末分项 0~100,可空(E-14)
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
        LocalDateTime publishedAt,
        String semester,
        LocalDateTime updatedAt,
        BigDecimal homeworkScore,
        BigDecimal routineScore,
        BigDecimal experimentScore,
        BigDecimal finalScore) {
}
