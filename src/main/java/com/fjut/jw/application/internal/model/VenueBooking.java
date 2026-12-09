package com.fjut.jw.application.internal.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 场地占用账本实体(application 模块内部,不对模块外暴露)。
 * 表结构由 Flyway V7007 管理;Y 类(场地预约)申请通过后写入,C 类(场地撤销)通过后置 CANCELLED;
 * (venue_id, book_date, start_period) 唯一约束为单日占用的粗兜底,区间相交由 SchedulePort 应用层精校(D-11);
 * venue_id 引用 V7002 场地表,不建跨模块外键,一致性由应用层保证。
 */
@Entity
@Table(name = "venue_booking")
public class VenueBooking {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long bookingId;

    /** 产生占用的 Y 类申请号;C 类申请引用本 booking_id 撤销 */
    @Column(name = "app_id", nullable = false, length = 12)
    private String appId;

    /** 场地编号,引用 V7002 场地表 */
    @Column(name = "venue_id", nullable = false, length = 8)
    private String venueId;

    /** 占用日期,单日占用 */
    @Column(name = "book_date", nullable = false)
    private LocalDate bookDate;

    /** 起始节次 1~10 */
    @Column(name = "start_period", nullable = false)
    private Integer startPeriod;

    /** 结束节次 1~10,不早于起始节次 */
    @Column(name = "end_period", nullable = false)
    private Integer endPeriod;

    /** ACTIVE 占用中 / CANCELLED 已撤销,存 V7007 ENUM 的英文状态值 */
    @Column(nullable = false, length = 10)
    private String status = "ACTIVE";

    /** 创建时间,由数据库默认值与 ON UPDATE 维护 */
    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    public Long getBookingId() {
        return bookingId;
    }

    public String getAppId() {
        return appId;
    }

    public void setAppId(String appId) {
        this.appId = appId;
    }

    public String getVenueId() {
        return venueId;
    }

    public void setVenueId(String venueId) {
        this.venueId = venueId;
    }

    public LocalDate getBookDate() {
        return bookDate;
    }

    public void setBookDate(LocalDate bookDate) {
        this.bookDate = bookDate;
    }

    public Integer getStartPeriod() {
        return startPeriod;
    }

    public void setStartPeriod(Integer startPeriod) {
        this.startPeriod = startPeriod;
    }

    public Integer getEndPeriod() {
        return endPeriod;
    }

    public void setEndPeriod(Integer endPeriod) {
        this.endPeriod = endPeriod;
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
