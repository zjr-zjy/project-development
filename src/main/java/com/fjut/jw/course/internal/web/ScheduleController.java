package com.fjut.jw.course.internal.web;

import com.fjut.jw.course.internal.application.ScheduleQueryService;
import com.fjut.jw.course.internal.application.ScheduleService;
import com.fjut.jw.course.internal.application.SemesterConfigService;
import com.fjut.jw.course.internal.web.dto.AvailableVenueDto;
import com.fjut.jw.course.internal.web.dto.CreatedIdDto;
import com.fjut.jw.course.internal.web.dto.ScheduleCreateRequest;
import com.fjut.jw.course.internal.web.dto.ScheduleDto;
import com.fjut.jw.course.internal.web.dto.ScheduleUpdateRequest;
import com.fjut.jw.course.internal.web.dto.SemesterConfigDetailDto;
import com.fjut.jw.course.internal.web.dto.TeachingTaskDto;
import com.fjut.jw.course.internal.web.dto.TimetableDto;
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
 * 排课管理与课表接口(C-11/C-12):排课管理(增删改查)仅管理员;
 * 三视角课表(FR-A2-C06,C-12)向本人开放——学生查本人、教师查本人、班级课表全部登录角色可查,
 * 管理员可按学号/工号代查学生/教师课表;课表数据含节次时间映射(4012 与排课口径一致);
 * SchedulePort(调停课/场地预约副作用)在 shared.ports 提供,D-11 副作用接线消费,不经本控制器。
 */
@RestController
@RequestMapping("/api/schedules")
public class ScheduleController {

    private final ScheduleService scheduleService;
    private final ScheduleQueryService scheduleQueryService;
    private final SemesterConfigService semesterConfigService;

    public ScheduleController(ScheduleService scheduleService,
                              ScheduleQueryService scheduleQueryService,
                              SemesterConfigService semesterConfigService) {
        this.scheduleService = scheduleService;
        this.scheduleQueryService = scheduleQueryService;
        this.semesterConfigService = semesterConfigService;
    }

    /**
     * 排课组合分页(C-11):教学班/学期/场地/星期过滤,仅管理员。
     */
    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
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
     * 排课详情(C-11),仅管理员。
     */
    @GetMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<ScheduleDto> detail(@PathVariable Long id) {
        return ApiResponse.ok(scheduleService.getDetail(id));
    }

    /**
     * 学生课表(C-12):学生查本人(会话身份),管理员可传 studentNo 代查;semester 必填。
     */
    @GetMapping("/student")
    @PreAuthorize("hasAnyRole('ADMIN','STUDENT')")
    public ApiResponse<TimetableDto> studentTimetable(
            @RequestParam(required = false) String studentNo,
            @RequestParam String semester) {
        return ApiResponse.ok(scheduleQueryService.studentTimetable(studentNo, semester));
    }

    /**
     * 教师课表(C-12):教师查本人(会话身份),管理员可传 teacherNo 代查;semester 必填。
     */
    @GetMapping("/teacher")
    @PreAuthorize("hasAnyRole('ADMIN','TEACHER')")
    public ApiResponse<TimetableDto> teacherTimetable(
            @RequestParam(required = false) String teacherNo,
            @RequestParam String semester) {
        return ApiResponse.ok(scheduleQueryService.teacherTimetable(teacherNo, semester));
    }

    /**
     * 班级课表(C-12):按班级聚合学生有效选课并集,全部登录角色可查;semester/className 必填。
     */
    @GetMapping("/class")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<TimetableDto> classTimetable(
            @RequestParam String className,
            @RequestParam String semester) {
        return ApiResponse.ok(scheduleQueryService.classTimetable(className, semester));
    }

    /**
     * 空教室查询(FR-A2-C07,C-13):场地全集减该时段已排课占用,全部登录角色可查;
     * 时段/周次校验与排课一致(4010/4012/9000),支持校区/楼栋/类型/容量筛选。
     */
    @GetMapping("/available-venues")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<java.util.List<AvailableVenueDto>> availableVenues(
            @RequestParam String semester,
            @RequestParam Integer dayOfWeek,
            @RequestParam Integer sectionStart,
            @RequestParam Integer sectionEnd,
            @RequestParam String weeks,
            @RequestParam(required = false) String campus,
            @RequestParam(required = false) String buildingCode,
            @RequestParam(required = false) String venueType,
            @RequestParam(required = false) Integer minCapacity) {
        return ApiResponse.ok(scheduleService.availableVenues(semester, dayOfWeek,
                sectionStart, sectionEnd, weeks, campus, buildingCode, venueType, minCapacity));
    }

    /**
     * 教学日历(C-13):学期起止/教学周/考试周/停课周+节次映射(semester_config 合并视图);
     * 学生禁查(任务书验收口径),教师/管理员可查。
     */
    @GetMapping("/calendar")
    @PreAuthorize("hasAnyRole('ADMIN','TEACHER')")
    public ApiResponse<SemesterConfigDetailDto> calendar(@RequestParam String semester) {
        return ApiResponse.ok(semesterConfigService.getDetail(semester, null));
    }

    /**
     * 教学任务信息(C-13):教师任教班+排课明细+选课人数;教师查本人,管理员按工号代查;学生禁查。
     */
    @GetMapping("/teaching-tasks")
    @PreAuthorize("hasAnyRole('ADMIN','TEACHER')")
    public ApiResponse<java.util.List<TeachingTaskDto>> teachingTasks(
            @RequestParam(required = false) String teacherNo,
            @RequestParam String semester) {
        return ApiResponse.ok(scheduleQueryService.teachingTasks(teacherNo, semester));
    }

    /**
     * 新增排课(C-11):三层冲突校验(4008 场地/4009 教师/周次交叉判定),4010 周次非法,
     * 4012 学期主数据或节次配置缺失,9000 时段/场地参数非法。
     */
    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Audited(action = "SCHEDULE_CREATE", objectType = "SCHEDULE")
    public ApiResponse<CreatedIdDto> create(@Valid @RequestBody ScheduleCreateRequest request) {
        return ApiResponse.ok(new CreatedIdDto(scheduleService.create(request)));
    }

    /**
     * 编辑排课(C-11):教学班与学期不可修改;冲突判定排除自身行。
     */
    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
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
    @PreAuthorize("hasRole('ADMIN')")
    @Audited(action = "SCHEDULE_DELETE", objectType = "SCHEDULE", objectId = "#id")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        scheduleService.delete(id);
        return ApiResponse.ok();
    }
}
