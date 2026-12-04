package com.fjut.jw.enrollment.internal.web;

import com.fjut.jw.enrollment.internal.application.EnrollmentQueryService;
import com.fjut.jw.enrollment.internal.application.EnrollmentService;
import com.fjut.jw.enrollment.internal.web.dto.AvailableCourseDto;
import com.fjut.jw.enrollment.internal.web.dto.EnrollRequest;
import com.fjut.jw.enrollment.internal.web.dto.EnrollResultDto;
import com.fjut.jw.shared.common.ApiResponse;
import com.fjut.jw.shared.common.PageResult;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 选课接口(FR-ENR-01/02,角色 D,D-03 交付选课提交、D-02 交付可选课程查询;
 * 退课 D-04、我的选课与名单 D-05)。
 * 仅学生可操作,身份由会话确定;余量不足 5002、非开放 5003、重复 5004、非在读 5001、并发冲突 5008。
 */
@RestController
@RequestMapping("/api/enrollments")
@PreAuthorize("hasRole('STUDENT')")
public class EnrollmentController {

    private final EnrollmentService enrollmentService;
    private final EnrollmentQueryService enrollmentQueryService;

    public EnrollmentController(EnrollmentService enrollmentService,
                                EnrollmentQueryService enrollmentQueryService) {
        this.enrollmentService = enrollmentService;
        this.enrollmentQueryService = enrollmentQueryService;
    }

    /**
     * 可选课程查询(FR-ENR-01,D-02):名称/编号关键字、教师、类别、学期组合过滤,
     * 分页返回含容量、余量与本人已选标记。
     */
    @GetMapping("/available")
    public ApiResponse<PageResult<AvailableCourseDto>> available(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String teacherName,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String semester,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok(enrollmentQueryService.availableCourses(
                keyword, teacherName, category, semester, page, size));
    }

    /**
     * 提交选课(FR-ENR-02):body 为 { courseId };同一事务完成校验、占名额与写入。
     */
    @PostMapping
    public ApiResponse<EnrollResultDto> enroll(@Valid @RequestBody EnrollRequest request) {
        return ApiResponse.ok(enrollmentService.enroll(request.courseId()));
    }
}
