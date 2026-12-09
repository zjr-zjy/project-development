package com.fjut.jw.course.internal.web;

import com.fjut.jw.course.internal.application.VenueService;
import com.fjut.jw.course.internal.web.dto.CreatedIdDto;
import com.fjut.jw.course.internal.web.dto.VenueCreateRequest;
import com.fjut.jw.course.internal.web.dto.VenueDto;
import com.fjut.jw.course.internal.web.dto.VenueStatusChangeRequest;
import com.fjut.jw.course.internal.web.dto.VenueUpdateRequest;
import com.fjut.jw.shared.audit.Audited;
import com.fjut.jw.shared.common.ApiResponse;
import com.fjut.jw.shared.common.PageResult;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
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
 * 场地管理接口(FR-A2-C01,C-08):16 栋 638 间场地的主数据维护,全部仅管理员。
 * 排课/空教室对场地的消费在 C-11/C-13 于模块内部实现,不经本控制器;编号即主键,id 以字符串返回(LA-01)。
 */
@RestController
@RequestMapping("/api/venues")
@PreAuthorize("hasRole('ADMIN')")
public class VenueController {

    private final VenueService venueService;

    public VenueController(VenueService venueService) {
        this.venueService = venueService;
    }

    /**
     * 场地列表(FR-A2-C01):校区/楼栋/楼层/类型/容量下限/状态过滤 + 分页,按编号排序。
     */
    @GetMapping
    public ApiResponse<PageResult<VenueDto>> list(
            @RequestParam(required = false) String campus,
            @RequestParam(required = false) String building,
            @RequestParam(required = false) Integer floor,
            @RequestParam(required = false) String venueType,
            @RequestParam(required = false) Integer minCapacity,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok(venueService.list(campus, building, floor, venueType,
                minCapacity, status, page, size));
    }

    /**
     * 场地详情(FR-A2-C01)。
     */
    @GetMapping("/{venueId}")
    public ApiResponse<VenueDto> detail(@PathVariable String venueId) {
        return ApiResponse.ok(venueService.get(venueId));
    }

    /**
     * 新增场地(FR-A2-C01):编号重复/楼栋清单外/楼层房间序超限返回 9000,仅管理员。
     */
    @PostMapping
    @Audited(action = "VENUE_CREATE", objectType = "VENUE")
    public ApiResponse<CreatedIdDto> create(@Valid @RequestBody VenueCreateRequest request) {
        return ApiResponse.ok(new CreatedIdDto(venueService.create(request)));
    }

    /**
     * 编辑场地(FR-A2-C01):编号不可修改,仅名称与容量,仅管理员。
     */
    @PutMapping("/{venueId}")
    @Audited(action = "VENUE_UPDATE", objectType = "VENUE", objectId = "#venueId")
    public ApiResponse<Void> update(@PathVariable String venueId,
                                    @Valid @RequestBody VenueUpdateRequest request) {
        venueService.update(venueId, request);
        return ApiResponse.ok();
    }

    /**
     * 状态变更(C-08):可用/停用,仅管理员。
     */
    @PatchMapping("/{venueId}/status")
    @Audited(action = "VENUE_STATUS_CHANGE", objectType = "VENUE", objectId = "#venueId")
    public ApiResponse<Void> changeStatus(@PathVariable String venueId,
                                          @Valid @RequestBody VenueStatusChangeRequest request) {
        venueService.changeStatus(venueId, request);
        return ApiResponse.ok();
    }

    /**
     * 删除场地(C-08):物理删除,仅管理员;C-11 引入排课引用后须先校验引用再删除。
     */
    @DeleteMapping("/{venueId}")
    @Audited(action = "VENUE_DELETE", objectType = "VENUE", objectId = "#venueId")
    public ApiResponse<Void> delete(@PathVariable String venueId) {
        venueService.delete(venueId);
        return ApiResponse.ok();
    }
}
