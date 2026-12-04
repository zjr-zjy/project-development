package com.fjut.jw.teacher.internal.web;

import com.fjut.jw.shared.audit.Audited;
import com.fjut.jw.shared.common.ApiResponse;
import com.fjut.jw.shared.common.PageResult;
import com.fjut.jw.teacher.internal.application.TeacherService;
import com.fjut.jw.teacher.internal.web.dto.CreatedIdDto;
import com.fjut.jw.teacher.internal.web.dto.TeacherCreateRequest;
import com.fjut.jw.teacher.internal.web.dto.TeacherListDto;
import com.fjut.jw.teacher.internal.web.dto.TeacherUpdateRequest;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 教师档案管理接口(FR-TEA-01/02,角色 B,仅管理员)。
 * 权限双重校验:类级 @PreAuthorize + shared URL 规则;
 * 停用/资格维护/候选选项为 B-06,个人档案 /api/teachers/me 为 B-08。
 */
@RestController
@RequestMapping("/api/teachers")
@PreAuthorize("hasRole('ADMIN')")
public class TeacherController {

    private final TeacherService teacherService;

    public TeacherController(TeacherService teacherService) {
        this.teacherService = teacherService;
    }

    @GetMapping
    public ApiResponse<PageResult<TeacherListDto>> list(
            @RequestParam(required = false) String teacherNo,
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String department,
            @RequestParam(required = false) String title,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok(teacherService.list(teacherNo, name, department, title, status, page, size));
    }

    @PostMapping
    @Audited(action = "TEACHER_CREATE", objectType = "TEACHER")
    public ApiResponse<CreatedIdDto> create(@Valid @RequestBody TeacherCreateRequest request) {
        return ApiResponse.ok(new CreatedIdDto(String.valueOf(teacherService.create(request))));
    }

    @PutMapping("/{id}")
    @Audited(action = "TEACHER_UPDATE", objectType = "TEACHER", objectId = "#id")
    public ApiResponse<Void> update(@PathVariable Long id,
                                    @Valid @RequestBody TeacherUpdateRequest request) {
        teacherService.update(id, request);
        return ApiResponse.ok();
    }
}
