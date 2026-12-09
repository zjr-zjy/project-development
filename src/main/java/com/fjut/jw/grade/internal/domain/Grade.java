package com.fjut.jw.grade.internal.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 成绩实体(grade 模块内部,不对模块外暴露)。
 * 表结构由 Flyway V6001 管理;成绩记录只能由选课成功事件初始化,enrollment_id 唯一对应选课记录,
 * 无手工新增入口;发布以 published_at 标记(经管理员确认口径),状态保留原值;
 * score 0~100、grade_point 0~4.0 由数据库 CHECK 兜底;跨模块不建外键,一致性由应用层保证。
 */
@Entity
@Table(name = "grade")
public class Grade {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 选课记录主键,引用 enrollment.id,唯一;成绩与选课记录一一对应 */
    @Column(name = "enrollment_id", nullable = false)
    private Long enrollmentId;

    /** 学生主键,引用 student.id,冗余便于查询 */
    @Column(name = "student_id", nullable = false)
    private Long studentId;

    /** 课程主键,引用 course.id(按学期开课),冗余便于查询 */
    @Column(name = "course_id", nullable = false)
    private Long courseId;

    /** 百分制成绩 0~100,待录入/缺考/缓考为 NULL */
    @Column(precision = 5, scale = 2)
    private BigDecimal score;

    /** 绩点 0~4.0,由 score 换算,缺考/缓考不参与为 NULL */
    @Column(name = "grade_point", precision = 3, scale = 2)
    private BigDecimal gradePoint;

    /** 待录入/已录入/缺考/缓考,存 V6001 CHECK 约束的中文状态值;发布以 published_at 标记 */
    @Column(nullable = false, length = 20)
    private String status = GradeStatus.PENDING.label();

    /** 录入教师主键,引用 teacher.id */
    @Column(name = "recorded_by")
    private Long recordedBy;

    /** 最近一次录入时间 */
    @Column(name = "recorded_at")
    private LocalDateTime recordedAt;

    /** 发布时间,NULL=未发布 */
    @Column(name = "published_at")
    private LocalDateTime publishedAt;

    /** 作业成绩 0~100,可空;单列总分模式(未提供分项)下恒为 NULL */
    @Column(name = "homework_score", precision = 5, scale = 1)
    private BigDecimal homeworkScore;

    /** 平时成绩 0~100,可空;单列总分模式下恒为 NULL */
    @Column(name = "routine_score", precision = 5, scale = 1)
    private BigDecimal routineScore;

    /** 实验成绩 0~100,仅教师可写(6012);管理员代录单列总分,实验列锁定留空 */
    @Column(name = "experiment_score", precision = 5, scale = 1)
    private BigDecimal experimentScore;

    /** 期末成绩 0~100,可空;单列总分模式下恒为 NULL */
    @Column(name = "final_score", precision = 5, scale = 1)
    private BigDecimal finalScore;

    /** 由数据库默认值与 ON UPDATE 维护,乐观锁依据(E-04 批量保存) */
    @Column(name = "updated_at", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    public Long getId() {
        return id;
    }

    public Long getEnrollmentId() {
        return enrollmentId;
    }

    public void setEnrollmentId(Long enrollmentId) {
        this.enrollmentId = enrollmentId;
    }

    public Long getStudentId() {
        return studentId;
    }

    public void setStudentId(Long studentId) {
        this.studentId = studentId;
    }

    public Long getCourseId() {
        return courseId;
    }

    public void setCourseId(Long courseId) {
        this.courseId = courseId;
    }

    public BigDecimal getScore() {
        return score;
    }

    public void setScore(BigDecimal score) {
        this.score = score;
    }

    public BigDecimal getGradePoint() {
        return gradePoint;
    }

    public void setGradePoint(BigDecimal gradePoint) {
        this.gradePoint = gradePoint;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Long getRecordedBy() {
        return recordedBy;
    }

    public void setRecordedBy(Long recordedBy) {
        this.recordedBy = recordedBy;
    }

    public LocalDateTime getRecordedAt() {
        return recordedAt;
    }

    public void setRecordedAt(LocalDateTime recordedAt) {
        this.recordedAt = recordedAt;
    }

    public LocalDateTime getPublishedAt() {
        return publishedAt;
    }

    public void setPublishedAt(LocalDateTime publishedAt) {
        this.publishedAt = publishedAt;
    }

    public BigDecimal getHomeworkScore() {
        return homeworkScore;
    }

    public void setHomeworkScore(BigDecimal homeworkScore) {
        this.homeworkScore = homeworkScore;
    }

    public BigDecimal getRoutineScore() {
        return routineScore;
    }

    public void setRoutineScore(BigDecimal routineScore) {
        this.routineScore = routineScore;
    }

    public BigDecimal getExperimentScore() {
        return experimentScore;
    }

    public void setExperimentScore(BigDecimal experimentScore) {
        this.experimentScore = experimentScore;
    }

    public BigDecimal getFinalScore() {
        return finalScore;
    }

    public void setFinalScore(BigDecimal finalScore) {
        this.finalScore = finalScore;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
