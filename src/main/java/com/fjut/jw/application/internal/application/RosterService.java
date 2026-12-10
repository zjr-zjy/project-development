package com.fjut.jw.application.internal.application;

import com.fjut.jw.application.internal.web.dto.RosterStudentDto;
import com.fjut.jw.application.internal.web.dto.TeachingClassRosterDto;
import com.fjut.jw.course.CourseApi;
import com.fjut.jw.course.CourseBasicDto;
import com.fjut.jw.enrollment.EnrollmentApi;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.security.CurrentUserDto;
import com.fjut.jw.shared.security.CurrentUserService;
import com.fjut.jw.shared.security.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 点名册服务(D-12):教学班信息 + 有效选课名单,前端点名册打印视图(D-13)数据源。
 * 教师仅限本人任教课程(经 CourseApi.teacherId 归属校验,越权 403 同一期 roster 口径),
 * 管理员任意课程,学生禁查 403;课程不存在由 CourseApi 抛业务异常。
 * 名单来自 EnrollmentApi.listActiveStudents(仅"已选",不含敏感字段)。
 */
@Service
public class RosterService {

    private final CourseApi courseApi;
    private final EnrollmentApi enrollmentApi;
    private final CurrentUserService currentUserService;

    public RosterService(CourseApi courseApi,
                         EnrollmentApi enrollmentApi,
                         CurrentUserService currentUserService) {
        this.courseApi = courseApi;
        this.enrollmentApi = enrollmentApi;
        this.currentUserService = currentUserService;
    }

    @Transactional(readOnly = true)
    public TeachingClassRosterDto roster(Long courseId) {
        requireCourseAccess(courseId);
        CourseBasicDto course = courseApi.getBasic(courseId);
        List<RosterStudentDto> students = enrollmentApi.listActiveStudents(courseId).stream()
                .map(student -> new RosterStudentDto(
                        student.studentNo(), student.studentName(), student.className()))
                .toList();
        return new TeachingClassRosterDto(courseId, course.courseNo(), course.name(),
                course.semester(), course.teacherName(), students);
    }

    /** 教师仅本人任教课程(越权 403),管理员放行,其他角色 403 */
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
}
