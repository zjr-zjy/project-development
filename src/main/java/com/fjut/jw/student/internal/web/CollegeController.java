package com.fjut.jw.student.internal.web;

import com.fjut.jw.shared.audit.Audited;
import com.fjut.jw.shared.common.ApiResponse;
import com.fjut.jw.shared.common.PageResult;
import com.fjut.jw.student.internal.application.CollegeService;
import com.fjut.jw.student.internal.web.dto.CollegeCreateRequest;
import com.fjut.jw.student.internal.web.dto.CollegeListDto;
import com.fjut.jw.student.internal.web.dto.CollegeUpdateRequest;
import com.fjut.jw.student.internal.web.dto.CreatedIdDto;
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
 * 学院主数据管理接口(FR-A2-B01,角色 B,仅管理员)。
 * 权限双重校验:类级 @PreAuthorize + shared URL 规则;
 * 00 校级教务处哨兵行为种子数据,编号不可修改、不可删除。
 */
@RestController
@RequestMapping("/api/colleges")
@PreAuthorize("hasRole('ADMIN')")
public class CollegeController {

    private final CollegeService collegeService;

    public CollegeController(CollegeService collegeService) {
        this.collegeService = collegeService;
    }

    @GetMapping
    public ApiResponse<PageResult<CollegeListDto>> list(
            @RequestParam(required = false) String collegeNo,
            @RequestParam(required = false) String name,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok(collegeService.list(collegeNo, name, page, size));
    }

    @GetMapping("/{id}")
    public ApiResponse<CollegeListDto> get(@PathVariable Long id) {
        return ApiResponse.ok(collegeService.get(id));
    }

    @PostMapping
    @Audited(action = "COLLEGE_CREATE", objectType = "COLLEGE")
    public ApiResponse<CreatedIdDto> create(@Valid @RequestBody CollegeCreateRequest request) {
        return ApiResponse.ok(new CreatedIdDto(String.valueOf(collegeService.create(request))));
    }

    @PutMapping("/{id}")
    @Audited(action = "COLLEGE_UPDATE", objectType = "COLLEGE", objectId = "#id")
    public ApiResponse<Void> update(@PathVariable Long id,
                                    @Valid @RequestBody CollegeUpdateRequest request) {
        collegeService.update(id, request);
        return ApiResponse.ok();
    }

    @DeleteMapping("/{id}")
    @Audited(action = "COLLEGE_DELETE", objectType = "COLLEGE", objectId = "#id")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        collegeService.delete(id);
        return ApiResponse.ok();
    }
}
