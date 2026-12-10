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
 * 学生档案实体(student 模块内部,不对模块外暴露)。
 * 表结构由 Flyway V2001 管理;学号唯一且不可修改由应用层强制;
 * status 取值 在读/休学/退学/毕业,状态机流转校验在 B-03 提供。
 */
@Entity
@Table(name = "student")
public class Student {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 学号,学校统一编制,创建后不可修改 */
    @Column(name = "student_no", nullable = false, length = 20)
    private String studentNo;

    @Column(nullable = false, length = 50)
    private String name;

    /** 男/女 */
    @Column(nullable = false, length = 1)
    private String gender;

    @Column(name = "class_name", nullable = false, length = 50)
    private String className;

    @Column(nullable = false, length = 100)
    private String major;

    /** 所属学院关联(college.id);存量回填失败保留 NULL,新数据经学院号/专业号强制关联(B-10) */
    @Column(name = "college_id")
    private Long collegeId;

    /** 所属专业关联(major.id);存量回填失败保留 NULL,新数据经学院号/专业号强制关联(B-10) */
    @Column(name = "major_id")
    private Long majorId;

    /** 4 位入学年份 */
    @Column(name = "grade_year", nullable = false)
    private Integer gradeYear;

    @Column(length = 20)
    private String phone;

    @Column(length = 100)
    private String email;

    /** 在读/休学/退学/毕业 */
    @Column(nullable = false, length = 20)
    private String status = "在读";

    @Column(name = "enroll_date", nullable = false)
    private LocalDate enrollDate;

    /** 由数据库默认值与 ON UPDATE 维护 */
    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    public Long getId() {
        return id;
    }

    public String getStudentNo() {
        return studentNo;
    }

    public void setStudentNo(String studentNo) {
        this.studentNo = studentNo;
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

    public String getClassName() {
        return className;
    }

    public void setClassName(String className) {
        this.className = className;
    }

    public String getMajor() {
        return major;
    }

    public void setMajor(String major) {
        this.major = major;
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

    public Integer getGradeYear() {
        return gradeYear;
    }

    public void setGradeYear(Integer gradeYear) {
        this.gradeYear = gradeYear;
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

    public LocalDate getEnrollDate() {
        return enrollDate;
    }

    public void setEnrollDate(LocalDate enrollDate) {
        this.enrollDate = enrollDate;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
