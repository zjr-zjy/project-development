package com.fjut.jw.enrollment.internal.repository;

import com.fjut.jw.enrollment.internal.model.EnrollmentEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/**
 * 选课事件数据访问(D-06)。
 * 重试任务扫描:待处理行,或失败且到期(next_retry_at <= 当前时间)的行。
 */
public interface EnrollmentEventRepository extends JpaRepository<EnrollmentEvent, Long> {

    /**
     * 按事件类型与状态集合查询(供对账统计成功事件)。
     */
    List<EnrollmentEvent> findByEventTypeAndStatusIn(String eventType, Collection<String> statuses);

    /**
     * 待投递事件:待处理,或失败且已到期重试。
     */
    @Query("SELECT e FROM EnrollmentEvent e WHERE e.status = :pending "
            + "OR (e.status = :failed AND e.nextRetryAt IS NOT NULL AND e.nextRetryAt <= :now)")
    List<EnrollmentEvent> findDeliverable(@Param("pending") String pending,
                                          @Param("failed") String failed,
                                          @Param("now") LocalDateTime now);
}
