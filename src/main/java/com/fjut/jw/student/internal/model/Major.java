package com.fjut.jw.student.internal.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 专业主数据实体(B-09,student 模块内部)。
 * 专业号=学院号(2位)+院内序号(2位),创建后不可修改;
 * moe_code 为教育部标准专业代码对照列,全表唯一;所属学院经 college_id 关联。
 */
@Entity
@Table(name = "major")
public class Major {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 专业号,4 位数字,创建后不可修改 */
    @Column(name = "major_no", nullable = false, length = 4)
    private String majorNo;

    @Column(nullable = false, length = 100)
    private String name;

    /** 教育部标准专业代码,如 080901、080910T */
    @Column(name = "moe_code", nullable = false, length = 10)
    private String moeCode;

    @Column(name = "college_id", nullable = false)
    private Long collegeId;

    /** 由数据库默认值与 ON UPDATE 维护 */
    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    public Long getId() {
        return id;
    }

    public String getMajorNo() {
        return majorNo;
    }

    public void setMajorNo(String majorNo) {
        this.majorNo = majorNo;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getMoeCode() {
        return moeCode;
    }

    public void setMoeCode(String moeCode) {
        this.moeCode = moeCode;
    }

    public Long getCollegeId() {
        return collegeId;
    }

    public void setCollegeId(Long collegeId) {
        this.collegeId = collegeId;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
