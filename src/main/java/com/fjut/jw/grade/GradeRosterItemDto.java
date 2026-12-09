package com.fjut.jw.grade;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 课程成绩名单条目(E-04,公开 DTO,字段即契约;E-14 分项扩展)。
 * 以有效选课名单为主数据左连接成绩记录,供教师录入页面与批量保存后刷新使用;
 * gradeId 为字符串(Long 序列化为字符串,LA-01 规范);updatedAt 供乐观锁回传;
 * 四分项仅分项模式录入后非空,单列总分模式/缺考/缓考下为 null。
 *
 * @param enrollmentId     选课记录主键
 * @param gradeId          成绩主键,无成绩记录时为 null(理论上事件消费后必存在,兜底)
 * @param studentId        学生主键
 * @param studentNo        学号
 * @param studentName      姓名
 * @param className        班级
 * @param score            百分制成绩,待录入/缺考/缓考为 null
 * @param status           待录入/已录入/缺考/缓考;已发布以 published 标记,状态保留原值
 * @param published        是否已发布(published_at 非空)
 * @param updatedAt        最近更新时间,乐观锁依据
 * @param homeworkScore    作业分项 0~100,可空(E-14)
 * @param routineScore     平时分项 0~100,可空(E-14)
 * @param experimentScore  实验分项 0~100,可空(E-14)
 * @param finalScore       期末分项 0~100,可空(E-14)
 */
public record GradeRosterItemDto(
        Long enrollmentId,
        String gradeId,
        Long studentId,
        String studentNo,
        String studentName,
        String className,
        BigDecimal score,
        String status,
        boolean published,
        LocalDateTime updatedAt,
        BigDecimal homeworkScore,
        BigDecimal routineScore,
        BigDecimal experimentScore,
        BigDecimal finalScore) {
}
