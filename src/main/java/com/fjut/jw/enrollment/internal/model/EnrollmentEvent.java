package com.fjut.jw.enrollment.internal.model;

import com.fjut.jw.enrollment.internal.domain.EnrollmentEventStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 选课成功事件本地事件表实体(enrollment 模块内部,不对模块外暴露)。
 * 表结构由 Flyway V5002 管理;与选课记录同事务写入(事件写入失败则选课事务回滚);
 * 事务提交后异步投递给成绩模块,失败按退避策略重试,last_error 不记录敏感信息。
 */
@Entity
@Table(name = "enrollment_event")
public class EnrollmentEvent {

    /** 事件类型常量:首期仅有选课成功事件 */
    public static final String TYPE_ENROLLMENT_SUCCEEDED = "ENROLLMENT_SUCCEEDED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_type", nullable = false, length = 50)
    private String eventType = TYPE_ENROLLMENT_SUCCEEDED;

    /** 事件 JSON:studentId、courseId、enrollmentId */
    @Column(nullable = false, length = 1000)
    private String payload;

    /** 待处理/成功/失败 */
    @Column(nullable = false, length = 10)
    private String status = EnrollmentEventStatus.PENDING.label();

    /** 已重试次数 */
    @Column(name = "retry_count", nullable = false)
    private Integer retryCount = 0;

    /** 下次重试时间,重试任务按 (status, next_retry_at) 扫描 */
    @Column(name = "next_retry_at")
    private LocalDateTime nextRetryAt;

    /** 最近一次失败原因,不写敏感信息 */
    @Column(name = "last_error", length = 500)
    private String lastError;

    /** 由数据库默认值维护 */
    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    /** 投递成功时间 */
    @Column(name = "processed_at")
    private LocalDateTime processedAt;

    public Long getId() {
        return id;
    }

    public String getEventType() {
        return eventType;
    }

    public void setEventType(String eventType) {
        this.eventType = eventType;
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

    public Integer getRetryCount() {
        return retryCount;
    }

    public void setRetryCount(Integer retryCount) {
        this.retryCount = retryCount;
    }

    public LocalDateTime getNextRetryAt() {
        return nextRetryAt;
    }

    public void setNextRetryAt(LocalDateTime nextRetryAt) {
        this.nextRetryAt = nextRetryAt;
    }

    public String getLastError() {
        return lastError;
    }

    public void setLastError(String lastError) {
        this.lastError = lastError;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getProcessedAt() {
        return processedAt;
    }

    public void setProcessedAt(LocalDateTime processedAt) {
        this.processedAt = processedAt;
    }
}
