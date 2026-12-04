package com.fjut.jw.course.internal.web;

import com.fjut.jw.course.internal.application.CourseService;
import com.fjut.jw.course.internal.web.dto.CourseCreateRequest;
import com.fjut.jw.course.internal.web.dto.CourseDetailDto;
import com.fjut.jw.course.internal.web.dto.CourseListDto;
import com.fjut.jw.course.internal.web.dto.CourseStatusChangeRequest;
import com.fjut.jw.course.internal.web.dto.CourseUpdateRequest;
import com.fjut.jw.course.internal.web.dto.CreatedIdDto;
import com.fjut.jw.shared.audit.Audited;
import com.fjut.jw.shared.common.ApiResponse;
import com.fjut.jw.shared.common.PageResult;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 课程档案管理接口(FR-CRS-01/02,角色 C)。
 * 查询对管理员与教师开放;新增/编辑仅管理员(方法级注解覆盖类级);
 * 状态变更为 C-03,容量下限校验与重算为 C-04,课程选项与教师课程为 C-06。
 * 权限双重校验:类级 @PreAuthorize + shared URL 规则。
 */
@RestController
@RequestMapping("/api/courses")
@PreAuthorize("hasAnyRole('ADMIN','TEACHER')")
public class CourseController {

    private final CourseService courseService;

    public CourseController(CourseService courseService) {
        this.courseService = courseService;
    }

    /**
     * 课程列表(FR-CRS-02):编号精确、名称模糊、学期/教师/状态精确,含余量实时计算。
     */
    @GetMapping
    public ApiResponse<PageResult<CourseListDto>> list(
            @RequestParam(required = false) String courseNo,
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String semester,
            @RequestParam(required = false) Long teacherId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok(courseService.list(courseNo, name, semester, teacherId, status, page, size));
    }

    /**
     * 课程详情(FR-CRS-02)。
     */
    @GetMapping("/{id}")
    public ApiResponse<CourseDetailDto> detail(@PathVariable Long id) {
        return ApiResponse.ok(courseService.getDetail(id));
    }

    /**
     * 新增课程(FR-CRS-01):初始状态待开放,仅管理员。
     */
    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Audited(action = "COURSE_CREATE", objectType = "COURSE")
    public ApiResponse<CreatedIdDto> create(@Valid @RequestBody CourseCreateRequest request) {
        return ApiResponse.ok(new CreatedIdDto(String.valueOf(courseService.create(request))));
    }

    /**
     * 课程状态变更(FR-CRS-03/04,C-03):开放选课、截止、结课、停用、重新启用,仅管理员。
     */
    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Audited(action = "COURSE_STATUS_CHANGE", objectType = "COURSE", objectId = "#id")
    public ApiResponse<Void> changeStatus(@PathVariable Long id,
                                          @Valid @RequestBody CourseStatusChangeRequest request) {
        courseService.changeStatus(id, request);
        return ApiResponse.ok();
    }

    /**
     * 编辑课程(FR-CRS-01):课程编号与学期不可修改,仅管理员。
     */
    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Audited(action = "COURSE_UPDATE", objectType = "COURSE", objectId = "#id")
    public ApiResponse<Void> update(@PathVariable Long id,
                                    @Valid @RequestBody CourseUpdateRequest request) {
        courseService.update(id, request);
        return ApiResponse.ok();
    }
}
