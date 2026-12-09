package com.fjut.jw.grade.internal.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 课程成绩比例实体(grade 模块内部,E-11)。
 * 表结构由 Flyway V7006 管理;course_id 存课程号(一期 course_no / 二期 K 规则 7 位),
 * 主键不带外键,'DEFAULT' 哨兵行为学校默认模板(课程未配置比例时兜底生效);
 * 四权重各 0~100 且合计=100 由数据库 CHECK 兜底(应用层 6013 校验);
 * locked 随该课程成绩首次发布置 1,发布后改动返回 6010。
 */
@Entity
@Table(name = "grade_ratio")
public class GradeRatio {

    /** 学校默认模板哨兵行 course_id 值 */
    public static final String DEFAULT_TEMPLATE_ID = "DEFAULT";

    /** 课程号(一期 course_no / 二期 K 规则 7 位);DEFAULT 为学校默认模板 */
    @Id
    @Column(name = "course_id", length = 7, nullable = false)
    private String courseId;

    /** 作业权重 0~100 */
    @Column(name = "homework_weight", nullable = false, precision = 5, scale = 2)
    private BigDecimal homeworkWeight;

    /** 平时权重 0~100 */
    @Column(name = "routine_weight", nullable = false, precision = 5, scale = 2)
    private BigDecimal routineWeight;

    /** 实验权重 0~100,可为 0(无实验环节课程) */
    @Column(name = "experiment_weight", nullable = false, precision = 5, scale = 2)
    private BigDecimal experimentWeight;

    /** 期末权重 0~100 */
    @Column(name = "final_weight", nullable = false, precision = 5, scale = 2)
    private BigDecimal finalWeight;

    /** 1=已随该课程成绩首次发布锁定,改动需走成绩提交返回申请(6010) */
    @Column(nullable = false)
    private Boolean locked = Boolean.FALSE;

    /** 由数据库默认值与 ON UPDATE 维护 */
    @Column(name = "updated_at", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    public String getCourseId() {
        return courseId;
    }

    public void setCourseId(String courseId) {
        this.courseId = courseId;
    }

    public BigDecimal getHomeworkWeight() {
        return homeworkWeight;
    }

    public void setHomeworkWeight(BigDecimal homeworkWeight) {
        this.homeworkWeight = homeworkWeight;
    }

    public BigDecimal getRoutineWeight() {
        return routineWeight;
    }

    public void setRoutineWeight(BigDecimal routineWeight) {
        this.routineWeight = routineWeight;
    }

    public BigDecimal getExperimentWeight() {
        return experimentWeight;
    }

    public void setExperimentWeight(BigDecimal experimentWeight) {
        this.experimentWeight = experimentWeight;
    }

    public BigDecimal getFinalWeight() {
        return finalWeight;
    }

    public void setFinalWeight(BigDecimal finalWeight) {
        this.finalWeight = finalWeight;
    }

    public Boolean getLocked() {
        return locked;
    }

    public void setLocked(Boolean locked) {
        this.locked = locked;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
