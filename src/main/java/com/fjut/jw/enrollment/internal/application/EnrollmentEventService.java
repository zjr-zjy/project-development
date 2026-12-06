package com.fjut.jw.enrollment.internal.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fjut.jw.enrollment.EnrollmentSucceededEvent;
import com.fjut.jw.enrollment.internal.domain.EnrollmentEventStatus;
import com.fjut.jw.enrollment.internal.model.Enrollment;
import com.fjut.jw.enrollment.internal.model.EnrollmentEvent;
import com.fjut.jw.enrollment.internal.repository.EnrollmentEventRepository;
import com.fjut.jw.shared.ports.GradeStatusPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 选课成功事件持久化与重试(FR-ENR-02 协作流程,角色 D,D-06)。
 * 设计(分工 D 6.4):
 * (1)事件与选课记录同事务写入 enrollment_event,写入失败则选课事务回滚;
 * (2)事务提交后立即投递(发布 Spring 应用事件,由成绩模块 E-03 监听),成功置"成功",
 *    失败置"失败"并按 1/5/15/30 分钟退避计算 next_retry_at,超过上限保留记录待人工处理;
 * (3)定时任务扫描"待处理"与"到期失败"事件补投,应用在提交后崩溃导致的漏投由此兜底;
 * (4)每日对账:有效选课经 GradeStatusPort 查无成绩记录时补发事件,保证成绩记录最终创建;
 *    成绩记录无有效选课的告警由角色 E 的对账负责。
 * 成绩模块消费必须幂等(E-03 约定),重复投递不得覆盖已录入成绩。
 */
@Service
public class EnrollmentEventService {

    private static final Logger log = LoggerFactory.getLogger(EnrollmentEventService.class);

    private final EnrollmentEventRepository eventRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final GradeStatusPort gradeStatusPort;
    private final ObjectMapper objectMapper;
    private final EnrollmentEventPersister persister;

    public EnrollmentEventService(EnrollmentEventRepository eventRepository,
                                  ApplicationEventPublisher eventPublisher,
                                  GradeStatusPort gradeStatusPort,
                                  ObjectMapper objectMapper,
                                  EnrollmentEventPersister persister) {
        this.eventRepository = eventRepository;
        this.eventPublisher = eventPublisher;
        this.gradeStatusPort = gradeStatusPort;
        this.objectMapper = objectMapper;
        this.persister = persister;
    }

    /**
     * 选课事务内调用:写入事件行(状态待处理),并注册事务提交后立即投递的同步器。
     * 事件写入失败则选课事务整体回滚;提交后投递失败不影响已提交的选课结果。
     */
    @Transactional
    public EnrollmentEvent append(Enrollment enrollment) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("studentId", enrollment.getStudentId());
        payload.put("courseId", enrollment.getCourseId());
        payload.put("enrollmentId", enrollment.getId());
        String payloadJson;
        try {
            payloadJson = objectMapper.writeValueAsString(payload);
        } catch (Exception serializationFailure) {
            // 序列化失败同样回滚选课事务,避免出现无事件的选课记录
            throw new IllegalStateException("选课事件序列化失败", serializationFailure);
        }

        EnrollmentEvent event = new EnrollmentEvent();
        event.setEventType(EnrollmentEvent.TYPE_ENROLLMENT_SUCCEEDED);
        event.setPayload(payloadJson);
        event = eventRepository.save(event);

        final Long savedEventId = event.getId();
        final Long enrollmentId = enrollment.getId();
        final Long studentId = enrollment.getStudentId();
        final Long courseId = enrollment.getCourseId();
        final LocalDateTime occurredAt = enrollment.getEnrollTime();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                deliver(savedEventId, savedEventId, enrollmentId, studentId, courseId, occurredAt);
            }
        });
        return event;
    }

    /**
     * 投递单条事件:发布 Spring 应用事件;成功/失败状态经 Persister 以 REQUIRES_NEW 落库,
     * 保证 afterCommit 场景下的状态更新不参与"刚提交完成"的旧事务而被丢弃。
     */
    public void deliver(Long rowId, Long eventId, Long enrollmentId, Long studentId,
                        Long courseId, LocalDateTime occurredAt) {
        try {
            eventPublisher.publishEvent(new EnrollmentSucceededEvent(
                    eventId, enrollmentId, studentId, courseId, occurredAt));
        } catch (Exception publishFailure) {
            String error = publishFailure.getMessage() == null
                    ? "投递失败(无详细原因)" : publishFailure.getMessage();
            persister.markFailed(rowId, error);
            log.warn("选课事件投递失败,eventId={},error={}", eventId, error, publishFailure);
            return;
        }
        persister.markSuccess(rowId);
    }

    /**
     * 定时补投(默认每分钟):扫描"待处理"与"到期失败"事件。
     * 覆盖应用在"提交后、投递前"崩溃导致的漏投;成绩模块消费幂等,重复投递安全。
     */
    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    @Transactional
    public void publishPending() {
        List<EnrollmentEvent> deliverable = eventRepository.findDeliverable(
                EnrollmentEventStatus.PENDING.label(),
                EnrollmentEventStatus.FAILED.label(),
                LocalDateTime.now());
        for (EnrollmentEvent row : deliverable) {
            deliver(row.getId(), row.getId(), extractPayloadId(row, "enrollmentId"),
                    extractPayloadId(row, "studentId"), extractPayloadId(row, "courseId"), null);
        }
    }

    /**
     * 每日对账(默认凌晨 3 点):有效选课经 GradeStatusPort 查无成绩记录时补发事件。
     * 成绩记录无有效选课的告警由角色 E 负责,不在本模块处理。
     */
    @Scheduled(cron = "0 0 3 * * *")
    @Transactional
    public void reconcile() {
        List<EnrollmentEvent> succeeded = eventRepository.findByEventTypeAndStatusIn(
                EnrollmentEvent.TYPE_ENROLLMENT_SUCCEEDED,
                List.of(EnrollmentEventStatus.SUCCESS.label()));
        int backfilled = 0;
        for (EnrollmentEvent event : succeeded) {
            Long studentId = extractPayloadId(event, "studentId");
            Long courseId = extractPayloadId(event, "courseId");
            Long enrollmentId = extractPayloadId(event, "enrollmentId");
            if (studentId == null || courseId == null || enrollmentId == null) {
                continue;
            }
            try {
                if (gradeStatusPort.getStatus(studentId, courseId) == null) {
                    // 成绩记录缺失:补发一条新事件行并立即投递
                    EnrollmentEvent backfill = new EnrollmentEvent();
                    backfill.setEventType(EnrollmentEvent.TYPE_ENROLLMENT_SUCCEEDED);
                    backfill.setPayload(event.getPayload());
                    backfill = eventRepository.save(backfill);
                    deliver(backfill.getId(), backfill.getId(), enrollmentId, studentId, courseId, null);
                    backfilled++;
                }
            } catch (Exception reconcileFailure) {
                // 对账单条失败不中断整体,下轮对账继续
                log.warn("对账查询成绩状态失败,enrollmentId={}", enrollmentId, reconcileFailure);
            }
        }
        if (backfilled > 0) {
            log.warn("对账补发选课事件 {} 条", backfilled);
        }
    }

    private Long extractPayloadId(EnrollmentEvent row, String field) {
        try {
            Map<?, ?> payload = objectMapper.readValue(row.getPayload(), Map.class);
            Object value = payload.get(field);
            return value == null ? null : ((Number) value).longValue();
        } catch (Exception parseFailure) {
            return null;
        }
    }
}
