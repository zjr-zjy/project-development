package com.fjut.jw.course.internal.web;

import com.fjut.jw.course.internal.application.ScheduleService;
import com.fjut.jw.course.internal.web.dto.CreatedIdDto;
import com.fjut.jw.course.internal.web.dto.ScheduleCreateRequest;
import com.fjut.jw.course.internal.web.dto.ScheduleDto;
import com.fjut.jw.course.internal.web.dto.ScheduleUpdateRequest;
import com.fjut.jw.shared.audit.Audited;
import com.fjut.jw.shared.common.ApiResponse;
import com.fjut.jw.shared.common.PageResult;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 排课管理接口(FR-A2-C05,C-11):为教学班安排时间槽与场地,全部仅管理员;
 * 三视角课表/空教室/教学日历对排课数据的消费在 C-12/C-13 于模块内部或课表 API 实现,不经本控制器;
 * SchedulePort(调停课/场地预约副作用)在 C-12 提供给 application 模块。
 */
@RestController
@RequestMapping("/api/schedules")
@PreAuthorize("hasRole('ADMIN')")
public class ScheduleController {

    private final ScheduleService scheduleService;

    public ScheduleController(ScheduleService scheduleService) {
        this.scheduleService = scheduleService;
    }

    /**
     * 排课组合分页(C-11):教学班/学期/场地/星期过滤。
     */
    @GetMapping
    public ApiResponse<PageResult<ScheduleDto>> list(
            @RequestParam(required = false) Long courseId,
            @RequestParam(required = false) String semester,
            @RequestParam(required = false) String venueId,
            @RequestParam(required = false) Integer dayOfWeek,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok(scheduleService.list(courseId, semester, venueId, dayOfWeek, page, size));
    }

    /**
     * 排课详情(C-11)。
     */
    @GetMapping("/{id}")
    public ApiResponse<ScheduleDto> detail(@PathVariable Long id) {
        return ApiResponse.ok(scheduleService.getDetail(id));
    }

    /**
     * 新增排课(C-11):三层冲突校验(4008 场地/4009 教师/周次交叉判定),4010 周次非法,
     * 4012 学期主数据或节次配置缺失,9000 时段/场地参数非法。
     */
    @PostMapping
    @Audited(action = "SCHEDULE_CREATE", objectType = "SCHEDULE")
    public ApiResponse<CreatedIdDto> create(@Valid @RequestBody ScheduleCreateRequest request) {
        return ApiResponse.ok(new CreatedIdDto(scheduleService.create(request)));
    }

    /**
     * 编辑排课(C-11):教学班与学期不可修改;冲突判定排除自身行。
     */
    @PutMapping("/{id}")
    @Audited(action = "SCHEDULE_UPDATE", objectType = "SCHEDULE", objectId = "#id")
    public ApiResponse<Void> update(@PathVariable Long id,
                                    @Valid @RequestBody ScheduleUpdateRequest request) {
        scheduleService.update(id, request);
        return ApiResponse.ok();
    }

    /**
     * 删除排课(C-11):物理删除,调停课"纯停课"副作用复用本语义(SchedulePort,C-12)。
     */
    @DeleteMapping("/{id}")
    @Audited(action = "SCHEDULE_DELETE", objectType = "SCHEDULE", objectId = "#id")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        scheduleService.delete(id);
        return ApiResponse.ok();
    }
}
