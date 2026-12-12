package com.fjut.jw.course.internal.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 学期配置实体(C-09,course 模块内部):节次时间映射,驱动课表渲染。
 * 学期起止/教学周数/考试周/停课周/当前学期标志由 student 模块学期主数据(V7001)承载,
 * 本表按学期码一对一补充节次维度;section_times 为紧凑 JSON 文本,结构校验在应用层。
 */
@Entity
@Table(name = "semester_config")
public class SemesterConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 学期码,完整学年式,须已存在于 student.semester 主数据(应用层校验,缺失 4012) */
    @Column(name = "semester_code", nullable = false, length = 20)
    private String semesterCode;

    /** 适用学院,关联 college.id;NULL=全局默认配置(全学院共用初始状态),可按学院覆盖(2026-12-12 拍板) */
    @Column(name = "college_id")
    private Long collegeId;

    /** 节次时间映射 JSON 紧凑串:[{"no":1,"startTime":"08:00","endTime":"08:45"},...],节次 1~10 */
    @Column(name = "section_times", nullable = false, columnDefinition = "text")
    private String sectionTimes;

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

    public Long getCollegeId() {
        return collegeId;
    }

    public void setCollegeId(Long collegeId) {
        this.collegeId = collegeId;
    }

    public String getSectionTimes() {
        return sectionTimes;
    }

    public void setSectionTimes(String sectionTimes) {
        this.sectionTimes = sectionTimes;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
