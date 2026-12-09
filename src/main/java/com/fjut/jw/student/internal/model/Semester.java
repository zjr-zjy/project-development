package com.fjut.jw.student.internal.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 学期主数据实体(B-09,student 模块内部)。
 * 学期码为完整学年式(如 2026-2027-1),创建后不可修改;
 * 默认 16 教学周、考试周自第 17 周起(考试周次须大于教学周数,数据库 CHECK 兜底);
 * 停课周次存逗号分隔列表;当前学期标志全表至多一行,由应用层切换保证。
 */
@Entity
@Table(name = "semester")
public class Semester {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 学期码,完整学年式,创建后不可修改 */
    @Column(name = "semester_code", nullable = false, length = 20)
    private String semesterCode;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    /** 教学周数,默认 16 */
    @Column(name = "teaching_weeks", nullable = false)
    private Integer teachingWeeks = 16;

    /** 考试周起始周次,默认 17(第 17 周起) */
    @Column(name = "exam_start_week", nullable = false)
    private Integer examStartWeek = 17;

    /** 停课周次,逗号分隔,如 10,11 */
    @Column(name = "break_weeks", length = 200)
    private String breakWeeks;

    /** 当前学期标志,全表至多一行 */
    @Column(name = "is_current", nullable = false)
    private boolean current;

    /** 由数据库默认值与 ON UPDATE 维护 */
    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    public Long getId() {
        return id;
    }

    public String getSemesterCode() {
        return semesterCode;
    }

    public void setSemesterCode(String semesterCode) {
        this.semesterCode = semesterCode;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public void setStartDate(LocalDate startDate) {
        this.startDate = startDate;
    }

    public LocalDate getEndDate() {
        return endDate;
    }

    public void setEndDate(LocalDate endDate) {
        this.endDate = endDate;
    }

    public Integer getTeachingWeeks() {
        return teachingWeeks;
    }

    public void setTeachingWeeks(Integer teachingWeeks) {
        this.teachingWeeks = teachingWeeks;
    }

    public Integer getExamStartWeek() {
        return examStartWeek;
    }

    public void setExamStartWeek(Integer examStartWeek) {
        this.examStartWeek = examStartWeek;
    }

    public String getBreakWeeks() {
        return breakWeeks;
    }

    public void setBreakWeeks(String breakWeeks) {
        this.breakWeeks = breakWeeks;
    }

    public boolean isCurrent() {
        return current;
    }

    public void setCurrent(boolean current) {
        this.current = current;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
