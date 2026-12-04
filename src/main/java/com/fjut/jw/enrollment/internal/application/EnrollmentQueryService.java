package com.fjut.jw.enrollment.internal.application;

import com.fjut.jw.course.CourseApi;
import com.fjut.jw.course.OpenCourseDto;
import com.fjut.jw.course.OpenCourseQuery;
import com.fjut.jw.enrollment.internal.domain.EnrollmentStatus;
import com.fjut.jw.enrollment.internal.model.Enrollment;
import com.fjut.jw.enrollment.internal.repository.EnrollmentRepository;
import com.fjut.jw.enrollment.internal.web.dto.AvailableCourseDto;
import com.fjut.jw.shared.common.PageResult;
import com.fjut.jw.shared.security.CurrentUserService;
import com.fjut.jw.shared.security.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 选课查询(FR-ENR-01,角色 D,D-02 交付可选课程查询;我的选课与名单 D-05)。
 * 可选课程以角色 C 的开放课程分页为主数据,再批量查询本模块有效选课记录标记"已选",
 * 避免逐条查询造成 N+1;已退记录不标记,余量实时来自 course 模块。
 */
@Service
public class EnrollmentQueryService {

    private final CourseApi courseApi;
    private final EnrollmentRepository repository;
    private final CurrentUserService currentUserService;

    public EnrollmentQueryService(CourseApi courseApi,
                                  EnrollmentRepository repository,
                                  CurrentUserService currentUserService) {
        this.courseApi = courseApi;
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
}
