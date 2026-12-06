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
 * 成绩变更留痕实体(grade 模块内部,角色 E)。
 * 表结构由 Flyway V6002 管理;只追加,不修改、不删除,保留不少于 180 天;
 * 已发布成绩仅管理员可改(E-07),修改必须填写原因并保留前后成绩值;
 * operator_id 引用管理员账户主键,不建跨模块外键。
 */
@Entity
@Table(name = "grade_change_log")
public class GradeChangeLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 成绩主键,引用 grade.id */
    @Column(name = "grade_id", nullable = false)
    private Long gradeId;

    /** 修改前成绩,修改前无成绩值为 NULL */
    @Column(name = "old_score", precision = 5, scale = 2)
    private BigDecimal oldScore;

    /** 修改后成绩 */
    @Column(name = "new_score", precision = 5, scale = 2)
    private BigDecimal newScore;

    /** 修改原因,必填(不少于 5 字) */
    @Column(nullable = false, length = 200)
    private String reason;

    /** 操作管理员账户主键,引用 user_account.id */
    @Column(name = "operator_id", nullable = false)
    private Long operatorId;

    /** 操作时间,由数据库默认值维护 */
    @Column(name = "operated_at", insertable = false, updatable = false)
    private LocalDateTime operatedAt;

    public Long getId() {
        return id;
    }

    public Long getGradeId() {
        return gradeId;
    }

    public void setGradeId(Long gradeId) {
        this.gradeId = gradeId;
    }

    public BigDecimal getOldScore() {
        return oldScore;
    }

    public void setOldScore(BigDecimal oldScore) {
        this.oldScore = oldScore;
    }

    public BigDecimal getNewScore() {
        return newScore;
    }

    public void setNewScore(BigDecimal newScore) {
        this.newScore = newScore;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public Long getOperatorId() {
        return operatorId;
    }

    public void setOperatorId(Long operatorId) {
        this.operatorId = operatorId;
    }

    public LocalDateTime getOperatedAt() {
        return operatedAt;
    }
}
