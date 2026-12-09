package com.fjut.jw.student.internal.web;

import com.fjut.jw.shared.audit.Audited;
import com.fjut.jw.shared.common.ApiResponse;
import com.fjut.jw.shared.common.PageResult;
import com.fjut.jw.student.internal.application.SemesterService;
import com.fjut.jw.student.internal.web.dto.CreatedIdDto;
import com.fjut.jw.student.internal.web.dto.SemesterCreateRequest;
import com.fjut.jw.student.internal.web.dto.SemesterListDto;
import com.fjut.jw.student.internal.web.dto.SemesterUpdateRequest;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 学期主数据管理接口(FR-A2-B01,角色 B,仅管理员)。
 * 权限双重校验:类级 @PreAuthorize + shared URL 规则;
 * 学期码创建后不可修改;当前学期标志全表唯一,置位自动切换;
 * 供角色 C 排课与教学班号(经 SemesterApi)读取起止与周次配置。
 */
@RestController
@RequestMapping("/api/semesters")
@PreAuthorize("hasRole('ADMIN')")
public class SemesterController {

    private final SemesterService semesterService;

    public SemesterController(SemesterService semesterService) {
        this.semesterService = semesterService;
    }

    @GetMapping
    public ApiResponse<PageResult<SemesterListDto>> list(
            @RequestParam(required = false) String semesterCode,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok(semesterService.list(semesterCode, page, size));
    }

    @GetMapping("/{id}")
    public ApiResponse<SemesterListDto> get(@PathVariable Long id) {
        return ApiResponse.ok(semesterService.get(id));
    }

    @PostMapping
    @Audited(action = "SEMESTER_CREATE", objectType = "SEMESTER")
    public ApiResponse<CreatedIdDto> create(@Valid @RequestBody SemesterCreateRequest request) {
        return ApiResponse.ok(new CreatedIdDto(String.valueOf(semesterService.create(request))));
    }

    @PutMapping("/{id}")
    @Audited(action = "SEMESTER_UPDATE", objectType = "SEMESTER", objectId = "#id")
    public ApiResponse<Void> update(@PathVariable Long id,
                                    @Valid @RequestBody SemesterUpdateRequest request) {
        semesterService.update(id, request);
        return ApiResponse.ok();
    }

    @DeleteMapping("/{id}")
    @Audited(action = "SEMESTER_DELETE", objectType = "SEMESTER", objectId = "#id")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        semesterService.delete(id);
        return ApiResponse.ok();
    }
}
