package com.fjut.jw.enrollment;

import java.time.LocalDateTime;

/**
 * 选课成功事件(D-01 契约,字段即契约)。
 * 选课事务提交后发布,成绩模块(角色 E)监听并初始化待录入成绩记录;
 * 事件处理失败不影响选课结果,由 enrollment_event 本地事件表保证可重试与最终一致。
 * 新增字段保持向后兼容,不删除已有字段。
 *
 * @param eventId      事件主键(enrollment_event.id)
 * @param enrollmentId 选课记录主键
 * @param studentId    学生主键
 * @param courseId     课程主键
 * @param occurredAt   选课成功时间
 */
public record EnrollmentSucceededEvent(
        Long eventId,
        Long enrollmentId,
        Long studentId,
        Long courseId,
        LocalDateTime occurredAt) {
}
