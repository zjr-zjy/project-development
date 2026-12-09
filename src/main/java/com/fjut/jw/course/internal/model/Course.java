package com.fjut.jw.course.internal.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 课程实体(course 模块内部,不对模块外暴露)。
 * 表结构由 Flyway V4001 管理;业务唯一键为"课程编号 + 学期",同一课程编号可跨学期重复开课;
 * selected_count 为名额计数器,只允许通过 C-05 的 reserveSeat/releaseSeat 条件更新修改,管理端不可直接编辑;
 * 课程不物理删除,有历史数据的课程只能停用(C-03 状态机提供);teacher_id 不建跨模块外键,由应用层校验。
 */
@Entity
@Table(name = "course")
public class Course {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 课程编号,创建后不可修改 */
    @Column(name = "course_no", nullable = false, length = 20)
    private String courseNo;

    @Column(nullable = false, length = 100)
    private String name;

    /** 学分 0.5~10,服务层校验下限 */
    @Column(nullable = false, precision = 3, scale = 1)
    private BigDecimal credits;

    /** 学时,正整数 */
    @Column(nullable = false)
    private Integer hours;

    /** 必修/选修/限选,首期文本 */
    @Column(nullable = false, length = 20)
    private String category;

    /** 学期,如 2026-2027-1 */
    @Column(nullable = false, length = 20)
    private String semester;

    /** 选课容量,正整数 */
    @Column(nullable = false)
    private Integer capacity;

    /** 已选人数计数器,仅供名额控制;默认 0,管理端不可直接编辑 */
    @Column(name = "selected_count", nullable = false)
    private Integer selectedCount = 0;

    /** 任课教师主键,引用 teacher.id,应用层校验在职状态 */
    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    /** 待开放/开放选课/已截止/已结课/停用;状态流转校验由 C-03 提供 */
    @Column(nullable = false, length = 20)
    private String status = "待开放";

    @Column
    private String description;

    /**
     * 教学班号(C-10):学期-学院号-专业号-序号,如 2026-2027-1-01-0101-2;
     * 开课指定学院与专业时由应用层生成,创建后不可修改;一期存量课程为 NULL,唯一键允许多行 NULL。
     */
    @Column(name = "teaching_class_no", length = 40)
    private String teachingClassNo;

    /** 开课学院主键(C-10),引用 student.college.id,应用层校验,不设跨模块外键 */
    @Column(name = "college_id")
    private Long collegeId;

    /** 面向专业主键(C-10),引用 student.major.id,应用层校验,不设跨模块外键 */
    @Column(name = "major_id")
    private Long majorId;

    /** 由数据库默认值与 ON UPDATE 维护 */
    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    public Long getId() {
        return id;
    }

    public String getCourseNo() {
        return courseNo;
    }

    public void setCourseNo(String courseNo) {
        this.courseNo = courseNo;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public BigDecimal getCredits() {
        return credits;
    }

    public void setCredits(BigDecimal credits) {
        this.credits = credits;
    }

    public Integer getHours() {
        return hours;
    }

    public void setHours(Integer hours) {
        this.hours = hours;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getSemester() {
        return semester;
    }

    public void setSemester(String semester) {
        this.semester = semester;
    }

    public Integer getCapacity() {
        return capacity;
    }

    public void setCapacity(Integer capacity) {
        this.capacity = capacity;
    }

    public Integer getSelectedCount() {
        return selectedCount;
    }

    public void setSelectedCount(Integer selectedCount) {
        this.selectedCount = selectedCount;
    }

    public Long getTeacherId() {
        return teacherId;
    }

    public void setTeacherId(Long teacherId) {
        this.teacherId = teacherId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getTeachingClassNo() {
        return teachingClassNo;
    }

    public void setTeachingClassNo(String teachingClassNo) {
        this.teachingClassNo = teachingClassNo;
    }

    public Long getCollegeId() {
        return collegeId;
    }

    public void setCollegeId(Long collegeId) {
        this.collegeId = collegeId;
    }

    public Long getMajorId() {
        return majorId;
    }

    public void setMajorId(Long majorId) {
        this.majorId = majorId;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
