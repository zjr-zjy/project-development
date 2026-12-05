package com.fjut.jw.enrollment.internal.web;

import com.fjut.jw.enrollment.internal.application.EnrollmentQueryService;
import com.fjut.jw.enrollment.internal.application.EnrollmentService;
import com.fjut.jw.enrollment.internal.web.dto.AvailableCourseDto;
import com.fjut.jw.enrollment.internal.web.dto.DropResultDto;
import com.fjut.jw.enrollment.internal.web.dto.EnrollRequest;
import com.fjut.jw.enrollment.internal.web.dto.EnrollResultDto;
import com.fjut.jw.shared.common.ApiResponse;
import com.fjut.jw.shared.common.PageResult;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 选课接口(FR-ENR-01/02/03,角色 D,D-03 选课提交、D-02 可选课程查询、D-04 退课;
 * 我的选课与名单 D-05)。
 * 仅学生可操作,身份由会话确定;退课窗口关闭 5005、成绩已定 5006、记录越权/不存在 5007。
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

    /**
     * 退课(FR-ENR-03,D-04):仅本人"已选"记录;退课窗口与成绩状态校验后
     * 在同一事务内释放名额并保留已退记录。
     */
    @PostMapping("/{id}/drop")
    public ApiResponse<DropResultDto> drop(@PathVariable Long id) {
        return ApiResponse.ok(enrollmentService.drop(id));
    }
}
