package com.fjut.jw.enrollment.internal.web;

import com.fjut.jw.enrollment.internal.application.EnrollmentService;
import com.fjut.jw.enrollment.internal.web.dto.EnrollRequest;
import com.fjut.jw.enrollment.internal.web.dto.EnrollResultDto;
import com.fjut.jw.shared.common.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 选课接口(FR-ENR-02,角色 D,D-03 交付选课提交;退课 D-04、可选课程查询 D-02、我的选课与名单 D-05)。
 * 仅学生可选课,身份由会话确定;余量不足 5002、非开放 5003、重复 5004、非在读 5001、并发冲突 5008。
 */
@RestController
@RequestMapping("/api/enrollments")
@PreAuthorize("hasRole('STUDENT')")
public class EnrollmentController {

    private final EnrollmentService enrollmentService;

    public EnrollmentController(EnrollmentService enrollmentService) {
        this.enrollmentService = enrollmentService;
    }

    /**
     * 提交选课(FR-ENR-02):body 为 { courseId };同一事务完成校验、占名额与写入。
     */
    @PostMapping
    public ApiResponse<EnrollResultDto> enroll(@Valid @RequestBody EnrollRequest request) {
        return ApiResponse.ok(enrollmentService.enroll(request.courseId()));
    }
}
