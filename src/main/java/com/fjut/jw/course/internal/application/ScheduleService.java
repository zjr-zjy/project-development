package com.fjut.jw.course.internal.application;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fjut.jw.course.internal.model.Course;
import com.fjut.jw.course.internal.model.CourseSchedule;
import com.fjut.jw.course.internal.model.Venue;
import com.fjut.jw.course.internal.repository.CourseRepository;
import com.fjut.jw.course.internal.repository.CourseScheduleRepository;
import com.fjut.jw.course.internal.repository.SemesterConfigRepository;
import com.fjut.jw.course.internal.repository.VenueRepository;
import com.fjut.jw.course.internal.web.dto.AvailableVenueDto;
import com.fjut.jw.course.internal.web.dto.ScheduleCreateRequest;
import com.fjut.jw.course.internal.web.dto.ScheduleDto;
import com.fjut.jw.course.internal.web.dto.ScheduleUpdateRequest;
import com.fjut.jw.course.internal.web.dto.SectionTimeDto;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.common.PageResult;
import com.fjut.jw.student.SemesterApi;
import com.fjut.jw.student.SemesterDto;
import com.fjut.jw.teacher.TeacherApi;
import com.fjut.jw.teacher.TeacherBasicDto;
import jakarta.persistence.criteria.Predicate;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 排课业务(FR-A2-C05,C-11):为教学班(course.id)安排星期/节次/周次/场地,三层冲突精校。
 *
 * 冲突三层(任务书口径):
 * 1. 场地占用(4008):同场地同学期同星期,周次集合相交且节次区间相交;唯一键 uk_schedule_slot
 *    仅拦"完全相同"行,并发竞态撞键时转为 4008;
 * 2. 教师时间冲突(4009):课程→任课教师→该教师同学期全部教学班的排课行,周次相交且节次相交;
 * 3. 周次交叉重叠(4008/4009 之内判定):1-8 与 8-18 在第 8 周重叠,唯一键防不了,按周集合判定。
 * 周次表达式非法(格式/超出教学周数)返回 4010;学期主数据或节次配置缺失返回 4012(节次范围
 * 依赖 C-09 学期配置,教学周数依赖 B-09 学期主数据);场地不存在或停用返回 9000(C-08 注释约定
 * 停用场地不可排课)。4011 排课截止的触发口径任务书未定义,暂未启用,待管理员确认后补充。
 * 实施方案三维中的"学生选课时间冲突"属 D 选课链路消费,其数据基础由 C-12 学生课表 API 提供。
 */
@Service
public class ScheduleService {

    /** 周次段:单周数字或区间 a-b */
    private static final Pattern WEEK_SEGMENT = Pattern.compile("^(\\d+)(-(\\d+))?$");
    private static final Pattern WEEKS_FORMAT =
            Pattern.compile("^\\d+(-\\d+)?(,\\d+(-\\d+)?)*$");

    /** 节次拍板口径:每天 1~10 节 */
    private static final int MAX_SECTION_NO = 10;

    private final CourseScheduleRepository scheduleRepository;
    private final CourseRepository courseRepository;
    private final VenueRepository venueRepository;
    private final SemesterConfigRepository semesterConfigRepository;
    private final SemesterApi semesterApi;
    private final TeacherApi teacherApi;
    private final ObjectMapper objectMapper;

    public ScheduleService(CourseScheduleRepository scheduleRepository,
                           CourseRepository courseRepository,
                           VenueRepository venueRepository,
                           SemesterConfigRepository semesterConfigRepository,
                           SemesterApi semesterApi,
                           TeacherApi teacherApi,
                           ObjectMapper objectMapper) {
        this.scheduleRepository = scheduleRepository;
        this.courseRepository = courseRepository;
        this.venueRepository = venueRepository;
        this.semesterConfigRepository = semesterConfigRepository;
        this.semesterApi = semesterApi;
        this.teacherApi = teacherApi;
        this.objectMapper = objectMapper;
    }

    /**
     * 新增排课(C-11):三层冲突校验通过后落库;学期上下文与场地校验见类注释。
     */
    @Transactional
    public String create(ScheduleCreateRequest request) {
        Course course = requireCourse(request.courseId());
        String semester = course.getSemester();
        Venue venue = requireVenue(request.venueId());
        SemesterContext context = requireSemesterContext(semester);
        Set<Integer> weekSet = parseWeeks(request.weeks(), context.teachingWeeks());
        validateSlot(request.dayOfWeek(), request.sectionStart(), request.sectionEnd(),
                context.maxSection());
        // 拍板(2026-12-12):初始排课仅周一~周五,周六/周日不得有初始课表;
        // 周末时段只能经调课申请(T 审批走 update 不受限)或管理员编辑已有排课行到达
        if (request.dayOfWeek() != null && request.dayOfWeek() > 5) {
            throw new BusinessException(ErrorCode.PARAM_INVALID,
                    "初始排课仅周一至周五(星期一~星期五),周末时段请走调课申请或编辑已有排课行:" + request.dayOfWeek());
        }

        checkConflicts(semester, request.venueId(), course, request.dayOfWeek(),
                request.sectionStart(), request.sectionEnd(), weekSet, null);

        CourseSchedule schedule = new CourseSchedule();
        schedule.setCourseId(course.getId());
        schedule.setSemester(semester);
        schedule.setDayOfWeek(request.dayOfWeek());
        schedule.setSectionStart(request.sectionStart());
        schedule.setSectionEnd(request.sectionEnd());
        schedule.setWeeks(request.weeks().trim());
        schedule.setVenueId(venue.getVenueId());
        try {
            return String.valueOf(scheduleRepository.saveAndFlush(schedule).getId());
        } catch (DataAccessException ex) {
            // 并发竞态撞唯一键(uk_schedule_slot)或唯一键等待死锁,与 4008 同义:同场地同时段被占用
            throw new BusinessException(ErrorCode.VENUE_TIME_CONFLICT,
                    "场地在该时段已被占用(并发提交):" + venue.getVenueId());
        }
    }

    /**
     * 编辑排课(C-11):教学班与学期不可修改(不随行变更),星期/节次/周次/场地可改;
     * 冲突判定排除自身行。
     */
    @Transactional
    public void update(Long id, ScheduleUpdateRequest request) {
        CourseSchedule schedule = requireSchedule(id);
        Course course = requireCourse(schedule.getCourseId());
        Venue venue = requireVenue(request.venueId());
        SemesterContext context = requireSemesterContext(schedule.getSemester());
        Set<Integer> weekSet = parseWeeks(request.weeks(), context.teachingWeeks());
        validateSlot(request.dayOfWeek(), request.sectionStart(), request.sectionEnd(),
                context.maxSection());

        checkConflicts(schedule.getSemester(), request.venueId(), course, request.dayOfWeek(),
                request.sectionStart(), request.sectionEnd(), weekSet, schedule.getId());

        schedule.setDayOfWeek(request.dayOfWeek());
        schedule.setSectionStart(request.sectionStart());
        schedule.setSectionEnd(request.sectionEnd());
        schedule.setWeeks(request.weeks().trim());
        schedule.setVenueId(venue.getVenueId());
        try {
            scheduleRepository.saveAndFlush(schedule);
        } catch (DataAccessException ex) {
            throw new BusinessException(ErrorCode.VENUE_TIME_CONFLICT,
                    "场地在该时段已被占用(并发提交):" + venue.getVenueId());
        }
    }

    /**
     * 删除排课(C-11):物理删除,调停课"纯停课"副作用经 SchedulePort(C-12)复用本方法语义。
     */
    @Transactional
    public void delete(Long id) {
        CourseSchedule schedule = requireSchedule(id);
        scheduleRepository.delete(schedule);
    }

    /**
     * 排课详情(C-11):组合课程编号/名称、任课教师与场地名称。
     */
    @Transactional(readOnly = true)
    public ScheduleDto getDetail(Long id) {
        return toDto(requireSchedule(id));
    }

    /**
     * 组合分页查询(C-11):教学班/学期/场地/星期过滤,按 id 排序,page 从 1 起、size 最大 100。
     */
    @Transactional(readOnly = true)
    public PageResult<ScheduleDto> list(Long courseId, String semester, String venueId,
                                        Integer dayOfWeek, int page, int size) {
        Specification<CourseSchedule> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (courseId != null) {
                predicates.add(cb.equal(root.get("courseId"), courseId));
            }
            if (hasText(semester)) {
                predicates.add(cb.equal(root.get("semester"), semester.trim()));
            }
            if (hasText(venueId)) {
                predicates.add(cb.equal(root.get("venueId"), venueId.trim()));
            }
            if (dayOfWeek != null) {
                predicates.add(cb.equal(root.get("dayOfWeek"), dayOfWeek));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        Page<CourseSchedule> result = scheduleRepository.findAll(spec,
                PageRequest.of(Math.max(page, 1) - 1, Math.min(Math.max(size, 1), 100),
                        Sort.by("id")));
        return PageResult.of(result.map(this::toDto));
    }

    /**
     * 空教室查询(FR-A2-C07,C-13):场地全集减去该时段已排课占用,支持校区/楼栋/类型/容量筛选;
     * 只返回"可用"状态场地;时段/周次校验与排课一致(4010/4012/9000),占用判定与排课同源,
     * 保证空教室结果与排课数据一致(验收口径)。
     */
    @Transactional(readOnly = true)
    public List<AvailableVenueDto> availableVenues(String semester, Integer dayOfWeek,
                                                   Integer sectionStart, Integer sectionEnd,
                                                   String weeks, String campus,
                                                   String buildingCode, String venueType,
                                                   Integer minCapacity) {
        SemesterContext context = requireSemesterContext(semester);
        Set<Integer> weekSet = parseWeeks(weeks, context.teachingWeeks());
        validateSlot(dayOfWeek, sectionStart, sectionEnd, context.maxSection());
        Set<String> occupied = scheduleRepository
                .findBySemesterAndDayOfWeek(semester, dayOfWeek).stream()
                .filter(row -> row.getSectionStart() <= sectionEnd
                        && sectionStart <= row.getSectionEnd())
                .filter(row -> !collectWeeks(row.getWeeks()).stream()
                        .filter(weekSet::contains).findFirst().isEmpty())
                .map(CourseSchedule::getVenueId)
                .collect(java.util.stream.Collectors.toSet());
        return venueRepository.findAll().stream()
                .filter(v -> "可用".equals(v.getStatus()))
                .filter(v -> !occupied.contains(v.getVenueId()))
                .filter(v -> !hasText(campus) || campus.equals(v.getCampus()))
                .filter(v -> !hasText(buildingCode) || buildingCode.equals(v.getBuildingCode()))
                .filter(v -> !hasText(venueType) || venueType.equals(v.getVenueType()))
                .filter(v -> minCapacity == null
                        || (v.getCapacity() != null && v.getCapacity() >= minCapacity))
                .map(v -> new AvailableVenueDto(v.getVenueId(), v.getVenueName(), v.getCampus(),
                        v.getBuildingCode(), v.getVenueType(), v.getCapacity()))
                .toList();
    }

    /** 冲突判定:场地维度(4008)与教师维度(4009),selfId 为编辑时排除的自身行 */
    private void checkConflicts(String semester, String venueId, Course course,
                                Integer dayOfWeek, Integer sectionStart, Integer sectionEnd,
                                Set<Integer> weekSet, Long selfId) {
        // 1. 场地占用:同场地同学期同星期,周次相交且节次相交
        for (CourseSchedule row : scheduleRepository.findBySemesterAndVenueId(semester, venueId)) {
            if (isSameSlot(row, selfId, dayOfWeek, sectionStart, sectionEnd, weekSet)) {
                throw new BusinessException(ErrorCode.VENUE_TIME_CONFLICT,
                        "场地 " + venueId + " 星期" + dayOfWeek + " 第 " + sectionStart + "-"
                                + sectionEnd + " 节 周次 " + weeksOf(row) + " 已被教学班 "
                                + row.getCourseId() + " 占用");
            }
        }
        // 2. 教师时间冲突:该教师同学期全部教学班的排课行(含本教学班其他行,同为教师时间占用)
        List<Long> courseIds = courseRepository
                .findByTeacherIdAndSemester(course.getTeacherId(), semester)
                .stream().map(Course::getId).collect(Collectors.toList());
        if (courseIds.isEmpty()) {
            return;
        }
        for (CourseSchedule row : scheduleRepository.findBySemesterAndCourseIdIn(semester, courseIds)) {
            if (isSameSlot(row, selfId, dayOfWeek, sectionStart, sectionEnd, weekSet)) {
                throw new BusinessException(ErrorCode.TEACHER_TIME_CONFLICT,
                        "教师同学期教学班 " + row.getCourseId() + " 星期" + row.getDayOfWeek()
                                + " 第 " + row.getSectionStart() + "-" + row.getSectionEnd()
                                + " 节 周次 " + weeksOf(row) + " 已有排课");
            }
        }
    }

    /** 同星期、节次区间相交且周次集合相交;selfId 排除编辑中的自身行 */
    private boolean isSameSlot(CourseSchedule row, Long selfId, Integer dayOfWeek,
                               Integer sectionStart, Integer sectionEnd, Set<Integer> weekSet) {
        if (selfId != null && selfId.equals(row.getId())) {
            return false;
        }
        if (!row.getDayOfWeek().equals(dayOfWeek)) {
            return false;
        }
        boolean sectionsOverlap = row.getSectionStart() <= sectionEnd
                && sectionStart <= row.getSectionEnd();
        if (!sectionsOverlap) {
            return false;
        }
        return !collectWeeks(row.getWeeks()).stream().filter(weekSet::contains).findFirst().isEmpty();
    }

    /**
     * 学期上下文(C-11):学期主数据缺失(教学周数不可得)或节次配置缺失(节次上限不可得)
     * 统一返回 4012,引导先维护学期主数据与学期配置。
     */
    private SemesterContext requireSemesterContext(String semester) {
        SemesterDto master = semesterApi.getByCode(semester);
        if (master == null) {
            throw new BusinessException(ErrorCode.SEMESTER_CONFIG_MISSING,
                    "学期主数据缺失:" + semester + ",请先维护学期主数据");
        }
        // 排课校验读全局默认配置行(2026-12-12 拍板:学院差异化为管理维度,校验基线取全局行)
        var config = semesterConfigRepository.findBySemesterCodeAndCollegeIdIsNull(semester)
                .or(() -> semesterConfigRepository.findBySemesterCodeOrderByIdAsc(semester)
                        .stream().findFirst())
                .orElseThrow(() -> new BusinessException(ErrorCode.SEMESTER_CONFIG_MISSING,
                        "学期配置缺失:" + semester + ",请先维护学期配置(节次映射)"));
        int maxSection = maxSectionOf(config.getSectionTimes());
        return new SemesterContext(master.teachingWeeks(), maxSection);
    }

    /** 学期配置节次映射的最大节次号,映射数据损坏返回 9000 */
    private int maxSectionOf(String sectionTimesJson) {
        try {
            List<SectionTimeDto> sections = objectMapper.readValue(sectionTimesJson,
                    new TypeReference<List<SectionTimeDto>>() {
                    });
            return sections.stream()
                    .map(SectionTimeDto::no)
                    .filter(java.util.Objects::nonNull)
                    .max(Integer::compareTo)
                    .orElse(MAX_SECTION_NO);
        } catch (Exception ex) {
            throw new BusinessException(ErrorCode.PARAM_INVALID, "学期配置节次映射数据损坏");
        }
    }

    /**
     * 节次与星期校验(C-11):星期 1~7、节次 1~10(拍板)且不超过该学期配置节数、
     * 结束不早于起始;违规统一 9000(排课时段无专用错误码)。
     */
    private void validateSlot(Integer dayOfWeek, Integer sectionStart, Integer sectionEnd,
                              int maxSection) {
        if (dayOfWeek == null || dayOfWeek < 1 || dayOfWeek > 7) {
            throw new BusinessException(ErrorCode.PARAM_INVALID,
                    "星期取值 1~7(星期一~星期日):" + dayOfWeek);
        }
        if (sectionStart == null || sectionEnd == null
                || sectionStart < 1 || sectionEnd > MAX_SECTION_NO) {
            throw new BusinessException(ErrorCode.PARAM_INVALID,
                    "节次取值 1~" + MAX_SECTION_NO + " 节:" + sectionStart + "-" + sectionEnd);
        }
        if (sectionStart > sectionEnd) {
            throw new BusinessException(ErrorCode.PARAM_INVALID,
                    "结束节次不得早于起始节次:" + sectionStart + "-" + sectionEnd);
        }
        if (sectionEnd > maxSection) {
            throw new BusinessException(ErrorCode.PARAM_INVALID,
                    "节次超出该学期配置节数(" + maxSection + " 节):" + sectionEnd);
        }
    }

    /**
     * 周次表达式解析(C-11):段列表逗号分隔,单周或区间 a-b(a<=b),
     * 全部周次须落在 1~教学周数;格式非法或超界统一 4010。返回展开的周集合供交叉判定。
     */
    private Set<Integer> parseWeeks(String weeks, int teachingWeeks) {
        if (weeks == null || !WEEKS_FORMAT.matcher(weeks.trim()).matches()) {
            throw new BusinessException(ErrorCode.WEEK_PATTERN_INVALID,
                    "周次格式非法,须为 1-16 或 1-8,10-16 等约定格式:" + weeks);
        }
        Set<Integer> result = new java.util.HashSet<>();
        for (String segment : weeks.trim().split(",")) {
            Matcher matcher = WEEK_SEGMENT.matcher(segment.trim());
            if (!matcher.matches()) {
                throw new BusinessException(ErrorCode.WEEK_PATTERN_INVALID,
                        "周次段格式非法:" + segment);
            }
            int start = Integer.parseInt(matcher.group(1));
            int end = matcher.group(3) == null ? start : Integer.parseInt(matcher.group(3));
            if (start > end) {
                throw new BusinessException(ErrorCode.WEEK_PATTERN_INVALID,
                        "周次区间非法(起点大于终点):" + segment);
            }
            if (start < 1 || end > teachingWeeks) {
                throw new BusinessException(ErrorCode.WEEK_PATTERN_INVALID,
                        "周次超出教学周数(" + teachingWeeks + " 周):" + segment);
            }
            for (int week = start; week <= end; week++) {
                result.add(week);
            }
        }
        if (result.isEmpty()) {
            throw new BusinessException(ErrorCode.WEEK_PATTERN_INVALID, "周次列表为空:" + weeks);
        }
        return result;
    }

    /** 冲突提示用:行周次原串(未校验场景容错展开) */
    private Set<Integer> collectWeeks(String weeks) {        Set<Integer> result = new java.util.HashSet<>();
        for (String segment : weeks.split(",")) {
            Matcher matcher = WEEK_SEGMENT.matcher(segment.trim());
            if (!matcher.matches()) {
                continue;
            }
            int start = Integer.parseInt(matcher.group(1));
            int end = matcher.group(3) == null ? start : Integer.parseInt(matcher.group(3));
            for (int week = start; week <= end; week++) {
                result.add(week);
            }
        }
        return result;
    }

    /** 冲突提示用:行周次原串 */
    private String weeksOf(CourseSchedule row) {
        return row.getWeeks();
    }

    private Course requireCourse(Long courseId) {
        return courseRepository.findById(courseId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID,
                        "教学班(课程)不存在:" + courseId));
    }

    private Venue requireVenue(String venueId) {
        Venue venue = venueRepository.findById(venueId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID,
                        "场地不存在:" + venueId));
        if (!"可用".equals(venue.getStatus())) {
            throw new BusinessException(ErrorCode.PARAM_INVALID,
                    "场地已停用,不可排课:" + venueId);
        }
        return venue;
    }

    private CourseSchedule requireSchedule(Long id) {
        return scheduleRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID,
                        "排课记录不存在:" + id));
    }

    private ScheduleDto toDto(CourseSchedule schedule) {
        Course course = courseRepository.findById(schedule.getCourseId()).orElse(null);
        String teacherName = null;
        if (course != null) {
            TeacherBasicDto teacher = teacherApi.getBasic(course.getTeacherId());
            teacherName = teacher == null ? null : teacher.name();
        }
        Venue venue = venueRepository.findById(schedule.getVenueId()).orElse(null);
        return new ScheduleDto(String.valueOf(schedule.getId()),
                String.valueOf(schedule.getCourseId()),
                course == null ? null : course.getCourseNo(),
                course == null ? null : course.getName(),
                teacherName,
                schedule.getSemester(),
                schedule.getDayOfWeek(), schedule.getSectionStart(), schedule.getSectionEnd(),
                schedule.getWeeks(), schedule.getVenueId(),
                venue == null ? null : venue.getVenueName());
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    /** 学期上下文:教学周数(主数据)与节次上限(学期配置) */
    private record SemesterContext(int teachingWeeks, int maxSection) {
    }
}
