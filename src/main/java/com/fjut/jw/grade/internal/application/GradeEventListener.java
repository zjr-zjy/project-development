package com.fjut.jw.grade.internal.application;

import com.fjut.jw.enrollment.EnrollmentSucceededEvent;
import com.fjut.jw.grade.internal.domain.Grade;
import com.fjut.jw.grade.internal.domain.GradeStatus;
import com.fjut.jw.grade.internal.infrastructure.GradeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 选课成功事件消费(角色 E,E-03)。
 * 监听角色 D 在选课事务提交后发布的 EnrollmentSucceededEvent,按 enrollment_id 幂等创建"待录入"成绩:
 * 已存在成绩记录时跳过,不得用事件中的空值覆盖已录入成绩;
 * 创建失败向上抛出,由角色 D 的 enrollment_event 退避重试机制重新投递(1/5/15/30 分钟),系统重启后可继续。
 * 幂等与并发兜底:uk_grade_enrollment 唯一约束保证重复投递不重复建记录。
 */
@Component
public class GradeEventListener {

    private static final Logger log = LoggerFactory.getLogger(GradeEventListener.class);

    private final GradeRepository gradeRepository;

    public GradeEventListener(GradeRepository gradeRepository) {
        this.gradeRepository = gradeRepository;
    }

    /**
     * 消费选课成功事件,幂等初始化待录入成绩。
     * REQUIRES_NEW:D-06 在选课事务提交后(afterCommit)同步投递,此时尚处旧事务清理阶段,
     * REQUIRED 会加入已提交的旧上下文导致插入不落库(LE-01 集成测试发现),
     * 必须开启独立事务才能保证待录入成绩即时创建;失败向上抛出,由 D 的退避重试重新投递。
     * E-03 联调口径:投递方式(异步包装由 D 负责)、重试参数(1/5/15/30 分钟)。
     *
     * @param event 选课成功事件(eventId/enrollmentId/studentId/courseId/occurredAt)
     */
    @EventListener
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onEnrollmentSucceeded(EnrollmentSucceededEvent event) {
        if (event == null || event.enrollmentId() == null
                || event.studentId() == null || event.courseId() == null) {
            // 非法事件按失败处理,由 D 记录 last_error 并重试
            throw new IllegalArgumentException("非法的选课成功事件: " + event);
        }
        if (gradeRepository.existsByEnrollmentId(event.enrollmentId())) {
            log.info("成绩已存在,幂等跳过事件投递: eventId={}, enrollmentId={}",
                    event.eventId(), event.enrollmentId());
            return;
        }
        Grade grade = new Grade();
        grade.setEnrollmentId(event.enrollmentId());
        grade.setStudentId(event.studentId());
        grade.setCourseId(event.courseId());
        // status 默认 GradeStatus.PENDING.label()="待录入",score/grade_point 为 NULL
        gradeRepository.save(grade);
        log.info("待录入成绩初始化完成: eventId={}, enrollmentId={}, studentId={}, courseId={}",
                event.eventId(), event.enrollmentId(), event.studentId(), event.courseId());
    }
}
