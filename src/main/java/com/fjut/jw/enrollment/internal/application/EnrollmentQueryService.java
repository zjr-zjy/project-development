package com.fjut.jw.enrollment.internal.application;

import com.fjut.jw.course.CourseApi;
import com.fjut.jw.course.CourseBasicDto;
import com.fjut.jw.course.OpenCourseDto;
import com.fjut.jw.course.OpenCourseQuery;
import com.fjut.jw.enrollment.internal.domain.EnrollmentStatus;
import com.fjut.jw.enrollment.internal.model.Enrollment;
import com.fjut.jw.enrollment.internal.repository.EnrollmentRepository;
import com.fjut.jw.enrollment.internal.web.dto.AvailableCourseDto;
import com.fjut.jw.enrollment.internal.web.dto.MyEnrollmentDto;
import com.fjut.jw.enrollment.internal.web.dto.RosterItemDto;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.common.PageResult;
import com.fjut.jw.shared.security.CurrentUserDto;
import com.fjut.jw.shared.security.CurrentUserService;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.StudentApi;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.Month;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 选课查询(FR-ENR-01/04/05,角色 D,D-02 可选课程查询、D-05 我的选课与名单)。
 * 可选课程以角色 C 的开放课程分页为主数据,再批量查询本模块有效选课记录标记"已选",
 * 避免逐条查询造成 N+1;名单经 StudentApi 组合学号/姓名/班级,不跨模块关联数据表;
 * 教师只能查看本人任教课程名单,名单导出仅管理员并记录审计。
 */
@Service
public class EnrollmentQueryService {

    private final CourseApi courseApi;
    private final StudentApi studentApi;
    private final EnrollmentRepository repository;
    private final CurrentUserService currentUserService;

    public EnrollmentQueryService(CourseApi courseApi,
                                  StudentApi studentApi,
                                  EnrollmentRepository repository,
                                  CurrentUserService currentUserService) {
        this.courseApi = courseApi;
        this.studentApi = studentApi;
        this.repository = repository;
        this.currentUserService = currentUserService;
    }

    /**
     * 可选课程查询(FR-ENR-01,分工 D 4.3):
     * 关键字(名称/编号)、教师姓名、类别、学期组合过滤,分页返回,含容量、余量与本人已选标记。
     */
    @Transactional(readOnly = true)
    public PageResult<AvailableCourseDto> availableCourses(String keyword, String teacherName,
                                                           String category, String semester,
                                                           int page, int size) {
        Long studentId = currentUserService.requireRole(Role.STUDENT).refId();

        PageResult<OpenCourseDto> courses =
                courseApi.listOpenCourses(new OpenCourseQuery(keyword, teacherName, category, semester), page, size);

        Set<Long> enrolledCourseIds = courses.items().isEmpty() ? Set.of()
                : repository.findByStudentIdAndCourseIdInAndStatus(
                        studentId,
                        courses.items().stream().map(OpenCourseDto::courseId).collect(Collectors.toSet()),
                        EnrollmentStatus.ENROLLED.label()).stream()
                        .map(Enrollment::getCourseId)
                        .collect(Collectors.toSet());

        List<AvailableCourseDto> items = courses.items().stream()
                .map(course -> new AvailableCourseDto(
                        String.valueOf(course.courseId()),
                        course.courseNo(),
                        course.name(),
                        course.credits(),
                        course.teacherName(),
                        course.category(),
                        course.capacity(),
                        course.remaining(),
                        enrolledCourseIds.contains(course.courseId())))
                .collect(Collectors.toList());

        return new PageResult<>(items, courses.total(), courses.page(), courses.size());
    }

    /**
     * 我的选课(FR-ENR-04,分工 D 4.3):本人当前学期的有效选课结果(status='已选'),
     * 课程信息经 CourseApi.getBasic 组合;semester 缺省取当前学期(与 C-06 口径一致)。
     * 首期单学生选课量小,按选课时间倒序全量取回后内存分页。
     */
    @Transactional(readOnly = true)
    public PageResult<MyEnrollmentDto> myEnrollments(String semester, int page, int size) {
        Long studentId = currentUserService.requireRole(Role.STUDENT).refId();
        String targetSemester = (semester == null || semester.isBlank())
                ? currentSemester(LocalDate.now()) : semester;

        List<MyEnrollmentDto> all = repository
                .findByStudentIdAndStatusOrderByEnrollTimeDesc(studentId, EnrollmentStatus.ENROLLED.label())
                .stream()
                .map(enrollment -> {
                    CourseBasicDto course = courseApi.getBasic(enrollment.getCourseId());
                    return new MyEnrollmentDto(
                            String.valueOf(enrollment.getId()),
                            String.valueOf(enrollment.getCourseId()),
                            course.courseNo(),
                            course.name(),
                            course.credits(),
                            course.teacherName(),
                            course.semester(),
                            enrollment.getEnrollTime(),
                            enrollment.getStatus());
                })
                .filter(dto -> targetSemester.equals(dto.semester()))
                .collect(Collectors.toList());

        return pageOf(all, page, size);
    }

    /**
     * 课程选课名单(FR-ENR-05):教师仅限本人任教课程(经 CourseApi 归属校验),管理员任意课程;
     * keyword 按学号/姓名模糊过滤。单课程名单量以容量为上限,全量取回后内存过滤与分页。
     */
    @Transactional(readOnly = true)
    public PageResult<RosterItemDto> courseRoster(Long courseId, String keyword, int page, int size) {
        requireCourseAccess(courseId);
        List<RosterItemDto> all = rosterItems(courseId, keyword);
        return pageOf(all, page, size);
    }

    /**
     * 名单导出数据(FR-ENR-05):权限校验同名单查询,返回全量名单(不受分页上限限制),
     * 导出动作由控制器记录审计。
     */
    @Transactional(readOnly = true)
    public List<RosterItemDto> courseRosterForExport(Long courseId) {
        requireCourseAccess(courseId);
        return rosterItems(courseId, null);
    }

    /**
     * 组装课程有效选课名单:经 StudentApi 组合学号/姓名/班级,可选按学号/姓名模糊过滤。
     */
    private List<RosterItemDto> rosterItems(Long courseId, String keyword) {
        List<RosterItemDto> all = repository
                .findByCourseIdAndStatusOrderByEnrollTimeAsc(courseId, EnrollmentStatus.ENROLLED.label())
                .stream()
                .map(enrollment -> {
                    var basic = studentApi.getBasic(enrollment.getStudentId());
                    return new RosterItemDto(
                            String.valueOf(enrollment.getId()),
                            String.valueOf(enrollment.getStudentId()),
                            basic.studentNo(),
                            basic.name(),
                            basic.className(),
                            enrollment.getEnrollTime());
                })
                .collect(Collectors.toList());
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            all = all.stream()
                    .filter(item -> item.studentNo().contains(kw) || item.studentName().contains(kw))
                    .collect(Collectors.toList());
        }
        return all;
    }

    /**
     * 教师仅可访问本人任教课程,越权返回 403;管理员放行;课程不存在时由 CourseApi 抛业务异常。
     */
    private void requireCourseAccess(Long courseId) {
        CurrentUserDto user = currentUserService.currentUser();
        if (user.role() == Role.ADMIN) {
            return;
        }
        if (user.role() != Role.TEACHER) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        Long teacherId = courseApi.getBasic(courseId).teacherId();
        if (!user.refId().equals(teacherId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
    }

    /**
     * 内存分页:page 从 1 开始,size 上限 100(导出场景传 Integer.MAX_VALUE 取全量)。
     */
    private <T> PageResult<T> pageOf(List<T> all, int page, int size) {
        int safeSize = Math.max(1, Math.min(size, 100));
        int safePage = Math.max(1, page);
        int fromIndex = Math.min((safePage - 1) * safeSize, all.size());
        int toIndex = Math.min(fromIndex + safeSize, all.size());
        return new PageResult<>(all.subList(fromIndex, toIndex), all.size(), safePage, safeSize);
    }

    /**
     * 当前学期口径(与 C-06 一致):9-1 月为"学年-1"学期(如 2026-2027-1),2-8 月为上一学年第二学期。
     */
    private String currentSemester(LocalDate date) {
        int year = date.getYear();
        Month month = date.getMonth();
        if (month.getValue() >= Month.SEPTEMBER.getValue()) {
            return year + "-" + (year + 1) + "-1";
        }
        if (month.getValue() <= Month.JANUARY.getValue()) {
            return (year - 1) + "-" + year + "-1";
        }
        return (year - 1) + "-" + year + "-2";
    }
}
