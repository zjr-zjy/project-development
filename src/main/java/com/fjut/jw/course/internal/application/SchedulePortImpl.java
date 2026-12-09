package com.fjut.jw.course.internal.application;

import com.fjut.jw.course.internal.web.dto.ScheduleCreateRequest;
import com.fjut.jw.course.internal.web.dto.ScheduleUpdateRequest;
import com.fjut.jw.shared.ports.SchedulePort;
import com.fjut.jw.shared.ports.ScheduleSlotDto;
import org.springframework.stereotype.Component;

/**
 * SchedulePort 实现(C-12):调停课/场地预约副作用直接复用 ScheduleService 的
 * 创建/编辑/删除语义,冲突校验与 REST 管理端完全一致(同一处代码路径,无旁路);
 * 副作用调用不落 @Audited(审计在申请模块的审批动作上)。
 */
@Component
public class SchedulePortImpl implements SchedulePort {

    private final ScheduleService scheduleService;

    public SchedulePortImpl(ScheduleService scheduleService) {
        this.scheduleService = scheduleService;
    }

    @Override
    public void reschedule(Long scheduleId, ScheduleSlotDto slot) {
        scheduleService.update(scheduleId, new ScheduleUpdateRequest(
                slot.dayOfWeek(), slot.sectionStart(), slot.sectionEnd(), slot.weeks(), slot.venueId()));
    }

    @Override
    public String occupy(Long courseId, ScheduleSlotDto slot) {
        return scheduleService.create(new ScheduleCreateRequest(
                courseId, slot.dayOfWeek(), slot.sectionStart(), slot.sectionEnd(), slot.weeks(), slot.venueId()));
    }

    @Override
    public void release(Long scheduleId) {
        scheduleService.delete(scheduleId);
    }
}
