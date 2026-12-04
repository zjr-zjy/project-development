package com.fjut.jw.teacher.internal.web;

import com.fjut.jw.shared.audit.Audited;
import com.fjut.jw.shared.common.ApiResponse;
import com.fjut.jw.shared.common.PageResult;
import com.fjut.jw.shared.security.CurrentUserDto;
import com.fjut.jw.shared.security.CurrentUserService;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.teacher.TeacherOptionDto;
import com.fjut.jw.teacher.internal.application.TeacherService;
import com.fjut.jw.teacher.internal.web.dto.CreatedIdDto;
import com.fjut.jw.teacher.internal.web.dto.TeacherCreateRequest;
import com.fjut.jw.teacher.internal.web.dto.TeacherListDto;
import com.fjut.jw.teacher.internal.web.dto.TeacherMeDto;
import com.fjut.jw.teacher.internal.web.dto.TeacherQualificationRequest;
import com.fjut.jw.teacher.internal.web.dto.TeacherStatusChangeRequest;
import com.fjut.jw.teacher.internal.web.dto.TeacherUpdateRequest;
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

import java.util.List;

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
    private final CurrentUserService currentUserService;

    public TeacherController(TeacherService teacherService, CurrentUserService currentUserService) {
        this.teacherService = teacherService;
        this.currentUserService = currentUserService;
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

    /**
     * 停用/恢复教师(B-06):停用后不出现在任课候选列表。
     */
    @PatchMapping("/{id}/status")
    @Audited(action = "TEACHER_STATUS_CHANGE", objectType = "TEACHER", objectId = "#id")
    public ApiResponse<Void> changeStatus(@PathVariable Long id,
                                          @Valid @RequestBody TeacherStatusChangeRequest request) {
        teacherService.changeStatus(id, request.status());
        return ApiResponse.ok();
    }

    /**
     * 任教资格维护(B-06):任教范围或专业方向文本说明。
     */
    @PutMapping("/{id}/qualification")
    @Audited(action = "TEACHER_QUALIFICATION_UPDATE", objectType = "TEACHER", objectId = "#id")
    public ApiResponse<Void> updateQualification(@PathVariable Long id,
                                                 @Valid @RequestBody TeacherQualificationRequest request) {
        teacherService.updateQualification(id, request.qualification());
        return ApiResponse.ok();
    }

    /**
     * 教师本人档案(B-08):按当前登录账户定位,只读;方法级注解覆盖类级 ADMIN。
     */
    @GetMapping("/me")
    @PreAuthorize("hasRole('TEACHER')")
    public ApiResponse<TeacherMeDto> me() {
        CurrentUserDto user = currentUserService.requireRole(Role.TEACHER);
        return ApiResponse.ok(teacherService.getMyProfile(user.refId()));
    }

    /**
     * 在职教师候选(B-06):按契约登录用户可访问(方法级注解覆盖类级 ADMIN);
     * 仅返回在职教师,按院系、姓名排序。
     */
    @GetMapping("/options")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<List<TeacherOptionDto>> options(
            @RequestParam(required = false) String department) {
        return ApiResponse.ok(teacherService.listActiveOptions(department));
    }
}
