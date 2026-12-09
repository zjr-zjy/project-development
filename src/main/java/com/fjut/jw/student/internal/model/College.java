package com.fjut.jw.student.internal.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 学院主数据实体(B-09,student 模块内部)。
 * 学院号两位数字全校唯一;00=校级教务处哨兵行(type=教务处),不可删除;
 * 表结构由 Flyway V7001 管理,种子含 00/01/02/03 四行。
 */
@Entity
@Table(name = "college")
public class College {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 学院号,两位数字,创建后不可修改 */
    @Column(name = "college_no", nullable = false, length = 2)
    private String collegeNo;

    @Column(nullable = false, length = 100)
    private String name;

    /** 学院/教务处 */
    @Column(nullable = false, length = 10)
    private String type = "学院";

    /** 由数据库默认值与 ON UPDATE 维护 */
    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    public Long getId() {
        return id;
    }

    public String getCollegeNo() {
        return collegeNo;
    }

    public void setCollegeNo(String collegeNo) {
        this.collegeNo = collegeNo;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
