package com.fjut.jw.course.internal.web;

import com.fjut.jw.course.internal.application.SemesterConfigService;
import com.fjut.jw.course.internal.web.dto.CreatedIdDto;
import com.fjut.jw.course.internal.web.dto.SemesterConfigCreateRequest;
import com.fjut.jw.course.internal.web.dto.SemesterConfigDetailDto;
import com.fjut.jw.course.internal.web.dto.SemesterConfigDto;
import com.fjut.jw.course.internal.web.dto.SemesterConfigUpdateRequest;
import com.fjut.jw.shared.audit.Audited;
import com.fjut.jw.shared.common.ApiResponse;
import com.fjut.jw.shared.common.PageResult;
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
 * 学期配置接口(FR-A2-C02,C-09):每天节次与起止时间映射,驱动课表渲染。
 * 管理维护(列表/新增/编辑/删除)仅管理员;按学期码查详情向全部登录用户开放,
 * 学生/教师课表渲染与教学日历展示经此读取节次映射(配置或主数据缺失返回 4012)。
 */
@RestController
@RequestMapping("/api/semester-configs")
public class SemesterConfigController {

    private final SemesterConfigService semesterConfigService;

    public SemesterConfigController(SemesterConfigService semesterConfigService) {
        this.semesterConfigService = semesterConfigService;
    }

    /**
     * 配置分页列表(C-09):仅管理员。
     */
    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<PageResult<SemesterConfigDto>> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok(semesterConfigService.list(page, size));
    }

    /**
     * 配置详情(C-09):按学期码,节次映射 + 学期主数据合并视图;全部登录用户(课表渲染消费)。
     * collegeId 可选(2026-12-12 拍板):携带时该学院覆盖行优先,缺失回落全局默认行;
     * 不携带读全局默认行(兼容既有消费方)。
     */
    @GetMapping("/{semesterCode}")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<SemesterConfigDetailDto> detail(@PathVariable String semesterCode,
                                                       @RequestParam(required = false) Long collegeId) {
        return ApiResponse.ok(semesterConfigService.getDetail(semesterCode, collegeId));
    }

    /**
     * 新增配置(C-09):学期主数据缺失 4012,学院主数据缺失/学期码重复/学院重复/映射非法 9000;仅管理员。
     * collegeId 可选:空=全局默认配置,非空=该学院覆盖配置(各学院初始状态一致,默认 10 节)。
     */
    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Audited(action = "SEMESTER_CONFIG_CREATE", objectType = "SEMESTER_CONFIG")
    public ApiResponse<CreatedIdDto> create(@Valid @RequestBody SemesterConfigCreateRequest request) {
        return ApiResponse.ok(new CreatedIdDto(semesterConfigService.create(request)));
    }

    /**
     * 编辑节次映射(按配置行 id,2026-12-12 拍板新增):学期码与学院维度不可修改;配置缺失 4012;仅管理员。
     * 主数据页第 3 Tab 对全局行与学院行统一走此端点。
     */
    @PutMapping("/id/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Audited(action = "SEMESTER_CONFIG_UPDATE", objectType = "SEMESTER_CONFIG", objectId = "#id")
    public ApiResponse<Void> updateById(@PathVariable Long id,
                                        @Valid @RequestBody SemesterConfigUpdateRequest request) {
        semesterConfigService.updateById(id, request);
        return ApiResponse.ok();
    }

    /**
     * 删除配置(按配置行 id,2026-12-12 拍板新增):物理删除;配置缺失 4012;仅管理员;
     * C-11 引入排课引用后须先校验引用再删除。
     */
    @DeleteMapping("/id/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Audited(action = "SEMESTER_CONFIG_DELETE", objectType = "SEMESTER_CONFIG", objectId = "#id")
    public ApiResponse<Void> deleteById(@PathVariable Long id) {
        semesterConfigService.deleteById(id);
        return ApiResponse.ok();
    }

    /**
     * 兼容保留:按学期码编辑全局默认行映射(既有调用方),学期码不可修改;全局行缺失 4012;仅管理员。
     */
    @PutMapping("/{semesterCode}")
    @PreAuthorize("hasRole('ADMIN')")
    @Audited(action = "SEMESTER_CONFIG_UPDATE", objectType = "SEMESTER_CONFIG", objectId = "#semesterCode")
    public ApiResponse<Void> update(@PathVariable String semesterCode,
                                    @Valid @RequestBody SemesterConfigUpdateRequest request) {
        semesterConfigService.update(semesterCode, request);
        return ApiResponse.ok();
    }

    /**
     * 兼容保留:按学期码删除全局默认行(既有调用方);物理删除;全局行缺失 4012;仅管理员。
     */
    @DeleteMapping("/{semesterCode}")
    @PreAuthorize("hasRole('ADMIN')")
    @Audited(action = "SEMESTER_CONFIG_DELETE", objectType = "SEMESTER_CONFIG", objectId = "#semesterCode")
    public ApiResponse<Void> delete(@PathVariable String semesterCode) {
        semesterConfigService.delete(semesterCode);
        return ApiResponse.ok();
    }
}
