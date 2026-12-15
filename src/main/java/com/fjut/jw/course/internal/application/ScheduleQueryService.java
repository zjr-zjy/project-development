package com.fjut.jw.course.internal.application;

import com.fjut.jw.course.internal.model.Course;
import com.fjut.jw.course.internal.model.CourseSchedule;
import com.fjut.jw.course.internal.model.Venue;
import com.fjut.jw.course.internal.repository.CourseRepository;
import com.fjut.jw.course.internal.repository.CourseScheduleRepository;
import com.fjut.jw.course.internal.repository.VenueRepository;
import com.fjut.jw.course.internal.web.dto.SemesterConfigDetailDto;
import com.fjut.jw.course.internal.web.dto.TeachingTaskDto;
import com.fjut.jw.course.internal.web.dto.TimetableDto;
import com.fjut.jw.course.internal.web.dto.TimetableEntryDto;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.ports.EnrollmentQueryPort;
import com.fjut.jw.shared.security.CurrentUserDto;
import com.fjut.jw.shared.security.CurrentUserService;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.StudentApi;
import com.fjut.jw.student.StudentRosterDto;
import com.fjut.jw.teacher.TeacherApi;
import com.fjut.jw.teacher.TeacherBasicDto;
import com.fjut.jw.teacher.TeacherOptionDto;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 三视角课表查询(FR-A2-C06,C-12):学生/教师/班级周视图数据 + 节次时间映射(C-09)。
 * 数据流(实施方案 §3.2 拍板口径):
 * - 学生课表 = 本人有效选课(EnrollmentApi,退课即时消失)→ 教学班(course)→ 排课行;
 * - 教师课表 = 任教教学班(course.teacher_id)→ 排课行;
 * - 班级课表 = StudentApi 班级学生集合 → 各生有效选课并集去重 → 排课行;
 * 节次时间映射经 SemesterConfigService.getDetail(学期主数据或配置缺失返回 4012,与排课口径一致);
 * 学生/教师本人课表经会话 refId 定位,管理员代查按学号/工号定位(经 StudentApi/TeacherApi 扩展查询)。
 */
@Service
public class ScheduleQueryService {

    private final CourseScheduleRepository scheduleRepository;
    private final CourseRepository courseRepository;
    private final VenueRepository venueRepository;
    private final SemesterConfigService semesterConfigService;
    private final EnrollmentQueryPort enrollmentQueryPort;
    private final StudentApi studentApi;
    private final TeacherApi teacherApi;
    private final CurrentUserService currentUserService;

    public ScheduleQueryService(CourseScheduleRepository scheduleRepository,
                                CourseRepository courseRepository,
                                VenueRepository venueRepository,
                                SemesterConfigService semesterConfigService,
                                EnrollmentQueryPort enrollmentQueryPort,
                                StudentApi studentApi,
                                TeacherApi teacherApi,
                                CurrentUserService currentUserService) {
        this.scheduleRepository = scheduleRepository;
        this.courseRepository = courseRepository;
        this.venueRepository = venueRepository;
        this.semesterConfigService = semesterConfigService;
        this.enrollmentQueryPort = enrollmentQueryPort;
        this.studentApi = studentApi;
        this.teacherApi = teacherApi;
        this.currentUserService = currentUserService;
    }

    /**
     * 学生课表(C-12):学生本人(会话 refId)或管理员代查(按学号);semester 必填。
     */
    @Transactional(readOnly = true)
    public TimetableDto studentTimetable(String studentNo, String semester) {
        requireSemester(semester);
        CurrentUserDto user = currentUserService.requireRole(Role.ADMIN, Role.STUDENT);
        Long studentId;
        String ownerNo;
        if (user.role() == Role.ADMIN) {
            if (studentNo == null || studentNo.isBlank()) {
                throw new BusinessException(ErrorCode.PARAM_INVALID, "管理员代查学生课表须提供学号");
            }
            StudentRosterDto student = studentApi.getRosterByStudentNo(studentNo.trim());
            if (student == null) {
                throw new BusinessException(ErrorCode.PARAM_INVALID, "学生不存在:" + studentNo);
            }
            studentId = Long.parseLong(student.id());
            ownerNo = student.studentNo();
        } else {
            studentId = requireRefId(user);
            ownerNo = user.username();
        }
        StudentRosterDto owner = studentApi.getRosterByStudentNo(ownerNo);
        String ownerName = owner == null ? ownerNo : owner.name();
        List<Long> courseIds = enrollmentQueryPort.listActiveCourseIds(studentId);
        return assemble(semester, ownerNo, ownerName, courseIds);
    }

    /**
     * 教师课表(C-12):教师本人(会话 refId)或管理员代查(按工号);semester 必填。
     */
    @Transactional(readOnly = true)
    public TimetableDto teacherTimetable(String teacherNo, String semester) {
        requireSemester(semester);
        CurrentUserDto user = currentUserService.requireRole(Role.ADMIN, Role.TEACHER);
        Long teacherId;
        String ownerNo;
        if (user.role() == Role.ADMIN) {
            if (teacherNo == null || teacherNo.isBlank()) {
                throw new BusinessException(ErrorCode.PARAM_INVALID, "管理员代查教师课表须提供工号");
            }
            TeacherOptionDto teacher = teacherApi.getByTeacherNo(teacherNo.trim());
            if (teacher == null) {
                throw new BusinessException(ErrorCode.PARAM_INVALID, "教师不存在或已停用:" + teacherNo);
            }
            teacherId = teacher.id();
            ownerNo = teacher.teacherNo();
        } else {
            teacherId = requireRefId(user);
            ownerNo = user.username();
        }
        TeacherBasicDto basic = teacherApi.getBasic(teacherId);
        List<Long> courseIds = courseRepository.findByTeacherIdAndSemester(teacherId, semester)
                .stream().map(Course::getId).toList();
        return assemble(semester, ownerNo, basic == null ? ownerNo : basic.name(), courseIds);
    }

    /**
     * 班级课表(C-12):按班级聚合全部在校学生的有效选课并集去重;semester/className 必填;
     * 班级不存在或无在校学生返回 9000。
     */
    @Transactional(readOnly = true)
    public TimetableDto classTimetable(String className, String semester) {
        requireSemester(semester);
        currentUserService.requireRole(Role.ADMIN, Role.TEACHER, Role.STUDENT);
        if (className == null || className.isBlank()) {
            throw new BusinessException(ErrorCode.PARAM_INVALID, "班级课表须提供班级名称");
        }
        List<StudentRosterDto> roster = studentApi.listStudents(className.trim(), null, null);
        if (roster.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAM_INVALID, "班级不存在或无在校学生:" + className);
        }
        Set<Long> courseIds = new LinkedHashSet<>();
        for (StudentRosterDto student : roster) {
            courseIds.addAll(enrollmentQueryPort.listActiveCourseIds(Long.parseLong(student.id())));
        }
        return assemble(semester, className.trim(), className.trim(), new ArrayList<>(courseIds));
    }

    /**
     * 教学任务信息(FR-A2-C07,C-13):教师任教教学班+排课明细+选课人数;
     * 教师本人(会话 refId)或管理员按工号代查;学生禁查由控制器角色注解承载。
     */
    @Transactional(readOnly = true)
    public List<TeachingTaskDto> teachingTasks(String teacherNo, String semester) {
        requireSemester(semester);
        CurrentUserDto user = currentUserService.requireRole(Role.ADMIN, Role.TEACHER);
        Long teacherId;
        String ownerNo;
        if (user.role() == Role.ADMIN) {
            if (teacherNo == null || teacherNo.isBlank()) {
                throw new BusinessException(ErrorCode.PARAM_INVALID, "管理员代查教学任务须提供工号");
            }
            TeacherOptionDto teacher = teacherApi.getByTeacherNo(teacherNo.trim());
            if (teacher == null) {
                throw new BusinessException(ErrorCode.PARAM_INVALID, "教师不存在或已停用:" + teacherNo);
            }
            teacherId = teacher.id();
            ownerNo = teacher.teacherNo();
        } else {
            teacherId = requireRefId(user);
            ownerNo = user.username();
        }
        List<Course> courses = courseRepository.findByTeacherIdAndSemester(teacherId, semester);
        List<TeachingTaskDto> tasks = new ArrayList<>();
        for (Course course : courses) {
            List<TimetableEntryDto> entries = scheduleRepository
                    .findByCourseIdAndSemester(course.getId(), semester)
                    .stream().map(this::toEntry).toList();
            tasks.add(new TeachingTaskDto(course.getCourseNo(), course.getName(), semester,
                    course.getTeachingClassNo(), course.getCapacity(), course.getSelectedCount(),
                    entries));
        }
        return tasks;
    }

    /** 学期上下文经 SemesterConfigService 复用 4012 口径,排课行按教学班集合过滤 */
    private TimetableDto assemble(String semester, String ownerNo, String ownerName,
                                  List<Long> courseIds) {
        SemesterConfigDetailDto config = semesterConfigService.getDetail(semester, null);
        List<CourseSchedule> rows = courseIds.isEmpty()
                ? List.of()
                : scheduleRepository.findBySemesterAndCourseIdIn(semester, courseIds);
        List<TimetableEntryDto> entries = rows.stream().map(this::toEntry).toList();
        return new TimetableDto(semester, ownerNo, ownerName, config.sections(), entries);
    }

    private TimetableEntryDto toEntry(CourseSchedule schedule) {
        Course course = courseRepository.findById(schedule.getCourseId()).orElse(null);
        String teacherName = null;
        if (course != null) {
            TeacherBasicDto teacher = teacherApi.getBasic(course.getTeacherId());
            teacherName = teacher == null ? null : teacher.name();
        }
        Venue venue = venueRepository.findById(schedule.getVenueId()).orElse(null);
        return new TimetableEntryDto(String.valueOf(schedule.getId()),
                String.valueOf(schedule.getCourseId()),
                course == null ? null : course.getCourseNo(),
                course == null ? null : course.getName(),
                teacherName,
                schedule.getVenueId(),
                venue == null ? null : venue.getVenueName(),
                schedule.getDayOfWeek(), schedule.getSectionStart(), schedule.getSectionEnd(),
                schedule.getWeeks());
    }

    private void requireSemester(String semester) {
        if (semester == null || semester.isBlank()) {
            throw new BusinessException(ErrorCode.PARAM_INVALID, "课表查询须提供学期");
        }
    }

    private Long requireRefId(CurrentUserDto user) {
        if (user.refId() == null) {
            throw new BusinessException(ErrorCode.PARAM_INVALID,
                    "当前账号未关联学生/教师身份,无法查询本人课表");
        }
        return user.refId();
    }

    /**
     * 按课程集合取排课时段(二期验收走查加固,角色 D 选课时间冲突判定行集):
     * 周次解析为周集合,非法段静默跳过(排课写入时已校验格式,查询不重复报错)。
     */
    @Transactional(readOnly = true)
    public java.util.List<com.fjut.jw.course.CourseScheduleSlotDto> listSlotsByCourseIds(
            java.util.Collection<Long> courseIds) {
        if (courseIds == null || courseIds.isEmpty()) {
            return java.util.List.of();
        }
        return scheduleRepository.findByCourseIdIn(courseIds).stream()
                .map(ScheduleQueryService::toSlotDto)
                .toList();
    }

    /**
     * 同学期指定场地集合的排课占用行(二期验收走查加固,角色 D 选课教室占用判定行集)。
     */
    @Transactional(readOnly = true)
    public java.util.List<com.fjut.jw.course.CourseScheduleSlotDto> listSlotsBySemesterAndVenues(
            String semester, java.util.Collection<String> venueIds) {
        if (semester == null || semester.isBlank() || venueIds == null || venueIds.isEmpty()) {
            return java.util.List.of();
        }
        return scheduleRepository.findBySemesterAndVenueIdIn(semester, venueIds).stream()
                .map(ScheduleQueryService::toSlotDto)
                .toList();
    }

    private static com.fjut.jw.course.CourseScheduleSlotDto toSlotDto(CourseSchedule row) {
        return new com.fjut.jw.course.CourseScheduleSlotDto(row.getCourseId(), row.getSemester(),
                row.getDayOfWeek(), row.getSectionStart(), row.getSectionEnd(),
                parseWeeksQuiet(row.getWeeks()), row.getWeeks(), row.getVenueId());
    }

    /** 周次段:单周数字或区间 a-b(与 ScheduleService 同正则) */
    private static final java.util.regex.Pattern WEEK_SEGMENT_QUIET =
            java.util.regex.Pattern.compile("^(\\d+)(-(\\d+))?$");

    /**
     * 周次表达式解析(查询场景):不校验教学周范围,非法段跳过,空表达式返回空集合。
     */
    private static java.util.Set<Integer> parseWeeksQuiet(String weeks) {
        java.util.Set<Integer> result = new java.util.HashSet<>();
        if (weeks == null || weeks.isBlank()) {
            return result;
        }
        for (String segment : weeks.split(",")) {
            java.util.regex.Matcher matcher = WEEK_SEGMENT_QUIET.matcher(segment.trim());
            if (!matcher.matches()) {
                continue;
            }
            int start = Integer.parseInt(matcher.group(1));
            int end = matcher.group(3) == null ? start : Integer.parseInt(matcher.group(3));
            if (end < start) {
                continue;
            }
            for (int week = start; week <= end; week++) {
                result.add(week);
            }
        }
        return result;
    }
}
