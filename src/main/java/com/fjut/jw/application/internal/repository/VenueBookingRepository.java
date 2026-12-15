package com.fjut.jw.application.internal.repository;

import com.fjut.jw.application.internal.model.VenueBooking;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 场地占用账本仓库(application 模块内部)。
 * 单日占用唯一性由 V7007 uk_venue_booking_venue_date_period 粗兜底,区间相交由 SchedulePort 精校(D-11)。
 */
public interface VenueBookingRepository extends JpaRepository<VenueBooking, Long> {

    /**
     * 按 Y 类申请号取占用记录(一类申请通过至多产生一条账本记录)。
     */
    Optional<VenueBooking> findByAppId(String appId);

    /**
     * 取某场地某日期的全部占用(含已撤销,供冲突校验与占用查询使用)。
     */
    List<VenueBooking> findByVenueIdAndBookDate(String venueId, java.time.LocalDate bookDate);

    /**
     * 按申请号集合取指定状态的占用(我的占用查询:本人 Y 类申请 → ACTIVE 占用),按 booking_id 升序。
     */
    List<VenueBooking> findByAppIdInAndStatusOrderByBookingIdAsc(List<String> appIds, String status);
}
