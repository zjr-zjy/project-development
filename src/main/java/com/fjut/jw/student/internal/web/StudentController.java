package com.fjut.jw.student.internal.web;

import com.fjut.jw.shared.audit.Audited;
import com.fjut.jw.shared.common.ApiResponse;
import com.fjut.jw.shared.common.PageResult;
import com.fjut.jw.student.internal.application.StudentService;
import com.fjut.jw.student.internal.web.dto.CreatedIdDto;
import com.fjut.jw.student.internal.web.dto.StudentCreateRequest;
import com.fjut.jw.student.internal.web.dto.StudentListDto;
import com.fjut.jw.student.internal.web.dto.StudentStatusChangeRequest;
import com.fjut.jw.student.internal.web.dto.StudentUpdateRequest;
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
 * 学生档案管理接口(FR-STU-01/02,角色 B,仅管理员)。
 * 权限双重校验:类级 @PreAuthorize + shared URL 规则;/api/students/me 个人档案为 B-08。
 */
@RestController
@RequestMapping("/api/students")
@PreAuthorize("hasRole('ADMIN')")
public class StudentController {

    private final StudentService studentService;

    public StudentController(StudentService studentService) {
        this.studentService = studentService;
    }

    @GetMapping
    public ApiResponse<PageResult<StudentListDto>> list(
            @RequestParam(required = false) String studentNo,
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String className,
            @RequestParam(required = false) String major,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok(studentService.list(studentNo, name, className, major, status, page, size));
    }

    @PostMapping
    @Audited(action = "STUDENT_CREATE", objectType = "STUDENT")
    public ApiResponse<CreatedIdDto> create(@Valid @RequestBody StudentCreateRequest request) {
        return ApiResponse.ok(new CreatedIdDto(String.valueOf(studentService.create(request))));
    }

    @PutMapping("/{id}")
    @Audited(action = "STUDENT_UPDATE", objectType = "STUDENT", objectId = "#id")
    public ApiResponse<Void> update(@PathVariable Long id,
                                    @Valid @RequestBody StudentUpdateRequest request) {
        studentService.update(id, request);
        return ApiResponse.ok();
    }

    @PatchMapping("/{id}/status")
    @Audited(action = "STUDENT_STATUS_CHANGE", objectType = "STUDENT", objectId = "#id")
    public ApiResponse<Void> changeStatus(@PathVariable Long id,
                                          @Valid @RequestBody StudentStatusChangeRequest request) {
        studentService.changeStatus(id, request.status(), request.reason());
        return ApiResponse.ok();
    }
}
