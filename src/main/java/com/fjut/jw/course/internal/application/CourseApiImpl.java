package com.fjut.jw.course.internal.application;

import com.fjut.jw.course.CourseApi;
import com.fjut.jw.course.CourseBasicDto;
import com.fjut.jw.course.CourseEnrollmentDto;
import com.fjut.jw.course.OpenCourseDto;
import com.fjut.jw.course.OpenCourseQuery;
import com.fjut.jw.shared.common.PageResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 课程公开 API 实现(C-05,角色 C):供角色 D 选课校验与名额占用/释放、
 * 角色 E 成绩与统计展示。只返回公开 DTO,不暴露 JPA 实体;
 * 名额变更必须由角色 D 在其事务内调用,本实现不自行提交事务。
 */
@Service
public class CourseApiImpl implements CourseApi {

    private final CourseService courseService;
    private final SeatService seatService;

    public CourseApiImpl(CourseService courseService, SeatService seatService) {
        this.courseService = courseService;
        this.seatService = seatService;
    }

    @Override
    @Transactional(readOnly = true)
    public CourseEnrollmentDto getForEnrollment(Long courseId) {
        return courseService.getForEnrollment(courseId);
    }

    @Override
    @Transactional
    public boolean reserveSeat(Long courseId) {
        return seatService.reserveSeat(courseId);
    }

    @Override
    @Transactional
    public boolean releaseSeat(Long courseId) {
        return seatService.releaseSeat(courseId);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResult<OpenCourseDto> listOpenCourses(OpenCourseQuery query, int page, int size) {
        return courseService.listOpenCourses(query, page, size);
    }

    @Override
    @Transactional(readOnly = true)
    public CourseBasicDto getBasic(Long courseId) {
        return courseService.getBasic(courseId);
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.List<CourseBasicDto> listByTeacher(Long teacherId, String semester) {
        return courseService.listByTeacher(teacherId, semester);
    }
}
