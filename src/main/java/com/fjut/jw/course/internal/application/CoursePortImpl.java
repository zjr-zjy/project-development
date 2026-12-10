package com.fjut.jw.course.internal.application;

import com.fjut.jw.course.CoursePort;
import com.fjut.jw.course.internal.model.Course;
import com.fjut.jw.course.internal.repository.CourseRepository;
import com.fjut.jw.course.internal.web.dto.CourseCreateRequest;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import org.springframework.stereotype.Component;

/**
 * CoursePort 实现(D-11):新开课申请通过后创建课程草稿。
 * 直接复用 CourseService.create 的全部校验与 K 规则生成(courseNo 传 null 触发),
 * 冲突与校验语义与 REST 管理端完全一致(同一处代码路径,无旁路);
 * 副作用调用不落 @Audited(审计在申请模块的审批动作上)。
 */
@Component
public class CoursePortImpl implements CoursePort {

    private final CourseService courseService;
    private final CourseRepository courseRepository;

    public CoursePortImpl(CourseService courseService, CourseRepository courseRepository) {
        this.courseService = courseService;
        this.courseRepository = courseRepository;
    }

    @Override
    public CourseDraftResult createDraft(CourseDraftRequest request) {
        Long courseId = courseService.create(new CourseCreateRequest(
                null,
                request.courseName(),
                request.credits(),
                request.hours(),
                request.nature(),
                request.semester(),
                request.capacity(),
                request.teacherId(),
                request.collegeId(),
                request.majorId(),
                null));
        Course course = courseRepository.findById(courseId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID,
                        "课程草稿创建后无法回读:" + courseId));
        return new CourseDraftResult(courseId, course.getCourseNo(), course.getTeachingClassNo());
    }
}
