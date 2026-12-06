package com.fjut.jw.enrollment.internal.application;

import com.fjut.jw.enrollment.internal.domain.EnrollmentEventStatus;
import com.fjut.jw.enrollment.internal.model.EnrollmentEvent;
import com.fjut.jw.enrollment.internal.repository.EnrollmentEventRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 选课事件状态落库(D-06)。
 * 独立 Bean + REQUIRES_NEW:事务提交后(afterCommit)的投递状态更新必须在新事务中提交,
 * 否则会参与"刚提交完成"的旧事务而被静默丢弃(事件行停留"待处理")。
 * 供 EnrollmentEventService 在 afterCommit、扫描器与对账中调用。
 */
@Service
public class EnrollmentEventPersister {

    private final EnrollmentEventRepository eventRepository;

    public EnrollmentEventPersister(EnrollmentEventRepository eventRepository) {
        this.eventRepository = eventRepository;
    }

    /**
     * 投递成功:置"成功"并记录投递时间。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markSuccess(Long rowId) {
        eventRepository.findById(rowId).ifPresent(row -> {
            if (EnrollmentEventStatus.SUCCESS.label().equals(row.getStatus())) {
                return;
            }
            row.setStatus(EnrollmentEventStatus.SUCCESS.label());
            row.setProcessedAt(LocalDateTime.now());
            row.setNextRetryAt(null);
            row.setLastError(null);
            eventRepository.save(row);
        });
    }

    /**
     * 投递失败:置"失败",累计重试次数,按退避间隔(1/5/15/30 分钟)排下次重试时间。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markFailed(Long rowId, String error) {
        eventRepository.findById(rowId).ifPresent(row -> {
            int retryCount = row.getRetryCount() == null ? 0 : row.getRetryCount();
            int[] backoffMinutes = {1, 5, 15, 30};
            int backoff = backoffMinutes[Math.min(retryCount, backoffMinutes.length - 1)];
            row.setStatus(EnrollmentEventStatus.FAILED.label());
            row.setRetryCount(retryCount + 1);
            row.setNextRetryAt(LocalDateTime.now().plusMinutes(backoff));
            row.setLastError(error != null && error.length() > 500
                    ? error.substring(0, 500) : (error == null ? "投递失败(无详细原因)" : error));
            eventRepository.save(row);
        });
    }
}
