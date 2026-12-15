package com.fjut.jw.teacher.internal.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 教师档案实体(teacher 模块内部,不对模块外暴露)。
 * 表结构由 Flyway V3001 管理;工号唯一且不可修改由应用层强制;
 * status 取值 在职/停用,停用后不出现在任课候选列表(B-06 提供)。
 */
@Entity
@Table(name = "teacher")
public class Teacher {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 工号,创建后不可修改 */
    @Column(name = "teacher_no", nullable = false, length = 20)
    private String teacherNo;

    @Column(nullable = false, length = 50)
    private String name;

    /** 男/女 */
    @Column(nullable = false, length = 1)
    private String gender;

    @Column(length = 50)
    private String title;

    @Column(nullable = false, length = 100)
    private String department;

    /** 所属学院关联(college.id);存量按院系名回填,新数据自 B-12 教师学院归属 API 起强制(B-10) */
    @Column(name = "college_id")
    private Long collegeId;

    /** 所属专业关联(major.id);自动生成工号的新教师必填,显式工号造数(V7010 前)可为空 */
    @Column(name = "major_id")
    private Long majorId;

    /** 入职时间;参与自动工号生成(取年份),新教师必填,存量为空 */
    @Column(name = "hire_date")
    private LocalDate hireDate;

    /** 任教范围或专业方向说明,首期文本 */
    @Column(length = 200)
    private String qualification;

    @Column(length = 20)
    private String phone;

    @Column(length = 100)
    private String email;

    /** 在职/停用 */
    @Column(nullable = false, length = 20)
    private String status = "在职";

    /** 由数据库默认值与 ON UPDATE 维护 */
    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    public Long getId() {
        return id;
    }

    public String getTeacherNo() {
        return teacherNo;
    }

    public void setTeacherNo(String teacherNo) {
        this.teacherNo = teacherNo;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getGender() {
        return gender;
    }

    public void setGender(String gender) {
        this.gender = gender;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDepartment() {
        return department;
    }

    public void setDepartment(String department) {
        this.department = department;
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

    public LocalDate getHireDate() {
        return hireDate;
    }

    public void setHireDate(LocalDate hireDate) {
        this.hireDate = hireDate;
    }

    public String getQualification() {
        return qualification;
    }

    public void setQualification(String qualification) {
        this.qualification = qualification;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
