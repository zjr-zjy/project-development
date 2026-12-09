package com.fjut.jw.student.internal.web;

import com.fjut.jw.shared.audit.Audited;
import com.fjut.jw.shared.common.ApiResponse;
import com.fjut.jw.shared.common.PageResult;
import com.fjut.jw.student.internal.application.MajorService;
import com.fjut.jw.student.internal.web.dto.CreatedIdDto;
import com.fjut.jw.student.internal.web.dto.MajorCreateRequest;
import com.fjut.jw.student.internal.web.dto.MajorListDto;
import com.fjut.jw.student.internal.web.dto.MajorUpdateRequest;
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
 * 专业主数据管理接口(FR-A2-B01,角色 B,仅管理员)。
 * 权限双重校验:类级 @PreAuthorize + shared URL 规则;
 * 专业号前两位须与所属学院号一致,创建后编号不可修改。
 */
@RestController
@RequestMapping("/api/majors")
@PreAuthorize("hasRole('ADMIN')")
public class MajorController {

    private final MajorService majorService;

    public MajorController(MajorService majorService) {
        this.majorService = majorService;
    }

    @GetMapping
    public ApiResponse<PageResult<MajorListDto>> list(
            @RequestParam(required = false) String majorNo,
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String collegeNo,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok(majorService.list(majorNo, name, collegeNo, page, size));
    }

    @GetMapping("/{id}")
    public ApiResponse<MajorListDto> get(@PathVariable Long id) {
        return ApiResponse.ok(majorService.get(id));
    }

    @PostMapping
    @Audited(action = "MAJOR_CREATE", objectType = "MAJOR")
    public ApiResponse<CreatedIdDto> create(@Valid @RequestBody MajorCreateRequest request) {
        return ApiResponse.ok(new CreatedIdDto(String.valueOf(majorService.create(request))));
    }

    @PutMapping("/{id}")
    @Audited(action = "MAJOR_UPDATE", objectType = "MAJOR", objectId = "#id")
    public ApiResponse<Void> update(@PathVariable Long id,
                                    @Valid @RequestBody MajorUpdateRequest request) {
        majorService.update(id, request);
        return ApiResponse.ok();
    }

    @DeleteMapping("/{id}")
    @Audited(action = "MAJOR_DELETE", objectType = "MAJOR", objectId = "#id")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        majorService.delete(id);
        return ApiResponse.ok();
    }
}
