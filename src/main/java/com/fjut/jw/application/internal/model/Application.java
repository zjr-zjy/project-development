package com.fjut.jw.application.internal.model;

import com.fjut.jw.application.internal.domain.ApplicationStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 通用申请实体(application 模块内部,不对模块外暴露)。
 * 表结构由 Flyway V7007 管理;主键为业务申请号 app_id(SQ 规则生成),非自增;
 * payload 为各类型结构化字段 JSON,不在申请表上为每种申请建列;
 * applicant_id/reviewer_id 存教师工号,不建跨模块外键,一致性由应用层保证。
 */
@Entity
@Table(name = "application")
public class Application {

    /** 申请号:SQ+类别码(1位)+日期(6位)+当日流水(3位),如 SQX251208001 */
    @Id
    @Column(name = "app_id", nullable = false, length = 12)
    private String appId;

    /** 类别码 X/T/Y/C/R/M,存 V7007 CHECK 约束的字典值 */
    @Column(nullable = false, length = 1)
    private String type;

    /** 申请人教师工号;管理员与学生无申请入口(接口层 7004) */
    @Column(name = "applicant_id", nullable = false, length = 12)
    private String applicantId;

    /** 各类型结构化字段 JSON 文本,MySQL JSON 列按字符串读写 */
    @Column(nullable = false, columnDefinition = "json")
    private String payload;

    /** PENDING/APPROVED/REJECTED/WITHDRAWN,存 V7007 ENUM 的英文状态值 */
    @Column(nullable = false, length = 10)
    private String status = ApplicationStatus.PENDING.value();

    /** 审核人工号,通过或驳回时记录 */
    @Column(name = "reviewer_id", length = 12)
    private String reviewerId;

    /** 审核时间 */
    @Column(name = "review_time")
    private LocalDateTime reviewTime;

    /** 驳回原因,驳回时必填(应用层校验) */
    @Column(name = "reject_reason", length = 200)
    private String rejectReason;

    /** 提交时间,由数据库默认值与 ON UPDATE 维护 */
    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    public String getAppId() {
        return appId;
    }

    public void setAppId(String appId) {
        this.appId = appId;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getApplicantId() {
        return applicantId;
    }

    public void setApplicantId(String applicantId) {
        this.applicantId = applicantId;
    }

    public String getPayload() {
        return payload;
    }

    public void setPayload(String payload) {
        this.payload = payload;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getReviewerId() {
        return reviewerId;
    }

    public void setReviewerId(String reviewerId) {
        this.reviewerId = reviewerId;
    }

    public LocalDateTime getReviewTime() {
        return reviewTime;
    }

    public void setReviewTime(LocalDateTime reviewTime) {
        this.reviewTime = reviewTime;
    }

    public String getRejectReason() {
        return rejectReason;
    }

    public void setRejectReason(String rejectReason) {
        this.rejectReason = rejectReason;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
