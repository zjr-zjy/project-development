package com.fjut.jw.student.internal.web;

import com.fjut.jw.shared.audit.Audited;
import com.fjut.jw.shared.common.ApiResponse;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.common.PageResult;
import com.fjut.jw.shared.security.CurrentUserDto;
import com.fjut.jw.shared.security.CurrentUserService;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.internal.application.StudentImportService;
import com.fjut.jw.student.internal.application.StudentService;
import com.fjut.jw.student.internal.web.dto.CreatedIdDto;
import com.fjut.jw.student.internal.web.dto.ImportResultDto;
import com.fjut.jw.student.internal.web.dto.StudentCreateRequest;
import com.fjut.jw.student.internal.web.dto.StudentListDto;
import com.fjut.jw.student.internal.web.dto.StudentMeDto;
import com.fjut.jw.student.internal.web.dto.StudentStatusChangeRequest;
import com.fjut.jw.student.internal.web.dto.StudentUpdateRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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
import org.springframework.web.multipart.MultipartFile;

/**
 * 学生档案管理接口(FR-STU-01/02/04,角色 B,仅管理员)。
 * 权限双重校验:类级 @PreAuthorize + shared URL 规则;/api/students/me 个人档案为 B-08。
 */
@RestController
@RequestMapping("/api/students")
@PreAuthorize("hasRole('ADMIN')")
public class StudentController {

    private final StudentService studentService;
    private final StudentImportService studentImportService;
    private final CurrentUserService currentUserService;

    public StudentController(StudentService studentService, StudentImportService studentImportService,
                             CurrentUserService currentUserService) {
        this.studentService = studentService;
        this.studentImportService = studentImportService;
        this.currentUserService = currentUserService;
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

    /**
     * 学生本人档案(B-08):按当前登录账户定位,只读;方法级注解覆盖类级 ADMIN。
     */
    @GetMapping("/me")
    @PreAuthorize("hasRole('STUDENT')")
    public ApiResponse<StudentMeDto> me() {
        CurrentUserDto user = currentUserService.requireRole(Role.STUDENT);
        return ApiResponse.ok(studentService.getMyProfile(user.refId()));
    }

    /**
     * 批量导入(FR-STU-04,B-04):CSV/XLSX,先全量校验后单事务写入;
     * 校验失败按契约返回 code=2006,data 携带行级错误清单。
     */
    @PostMapping("/import")
    @Audited(action = "STUDENT_IMPORT", objectType = "STUDENT")
    public ApiResponse<ImportResultDto> importStudents(@RequestParam("file") MultipartFile file) {
        ImportResultDto result = studentImportService.importStudents(file);
        if (!result.errors().isEmpty()) {
            return new ApiResponse<>(ErrorCode.IMPORT_DATA_INVALID.getCode(),
                    ErrorCode.IMPORT_DATA_INVALID.getMessage(), result);
        }
        return ApiResponse.ok(result);
    }

    /**
     * 下载导入模板(B-04):xlsx 文件流,非 JSON 返回。
     */
    @GetMapping("/import-template")
    public ResponseEntity<byte[]> importTemplate() {
        byte[] content = studentImportService.buildTemplate();
        // 下载文件名中文化(界面英文清理):RFC 5987 编码,对齐选课名单导出先例
        String fileName = java.net.URLEncoder.encode(
                "学生导入模板.xlsx", java.nio.charset.StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename*=UTF-8''" + fileName)
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(content);
    }
}
