package com.fjut.jw.enrollment.internal.model;

import com.fjut.jw.enrollment.internal.domain.EnrollmentStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 选课记录实体(enrollment 模块内部,不对模块外暴露)。
 * 表结构由 Flyway V5001 管理;(student_id, course_id) 联合唯一是重复选课的最终兜底;
 * 退课不物理删除:状态置为"已退"并记录 drop_time,重新选课复用原记录;
 * student_id/course_id 不建跨模块外键,一致性由应用层保证。
 */
@Entity
@Table(name = "enrollment")
public class Enrollment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 学生主键,引用 student.id,应用层保证存在且在读 */
    @Column(name = "student_id", nullable = false)
    private Long studentId;

    /** 课程主键,引用 course.id,应用层保证课程存在且开放选课 */
    @Column(name = "course_id", nullable = false)
    private Long courseId;

    /** 已选/已退,存 V5001 CHECK 约束的中文状态值;有效记录为"已选" */
    @Column(nullable = false, length = 10)
    private String status = EnrollmentStatus.ENROLLED.label();

    /** 最近一次选课时间,重选复用时更新 */
    @Column(name = "enroll_time", nullable = false)
    private LocalDateTime enrollTime;

    /** 退课时间,重选复用时清空 */
    @Column(name = "drop_time")
    private LocalDateTime dropTime;

    /** 由数据库默认值与 ON UPDATE 维护 */
    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    public Long getId() {
        return id;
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

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public LocalDateTime getEnrollTime() {
        return enrollTime;
    }

    public void setEnrollTime(LocalDateTime enrollTime) {
        this.enrollTime = enrollTime;
    }

    public LocalDateTime getDropTime() {
        return dropTime;
    }

    public void setDropTime(LocalDateTime dropTime) {
        this.dropTime = dropTime;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
