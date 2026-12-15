package com.fjut.jw.application.internal.web;

import com.fjut.jw.application.internal.application.ApplicationQueryService;
import com.fjut.jw.application.internal.application.ApplicationService;
import com.fjut.jw.application.internal.application.ApplicationSubmitService;
import com.fjut.jw.application.internal.model.Application;
import com.fjut.jw.application.internal.web.dto.ApplicationListItemDto;
import com.fjut.jw.application.internal.web.dto.ApplicationReviewRequest;
import com.fjut.jw.application.internal.web.dto.ApplicationReviewedDto;
import com.fjut.jw.application.internal.web.dto.ApplicationSubmitRequest;
import com.fjut.jw.application.internal.web.dto.ApplicationSubmittedDto;
import com.fjut.jw.application.internal.web.dto.MyBookingDto;
import com.fjut.jw.shared.common.ApiResponse;
import com.fjut.jw.shared.common.PageResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 申请提交与审核接口(FR-APP,角色 D,D-10/D-11)。
 * POST /api/applications 提交:URL 层 authenticated 兜底不拦角色,
 * 越权发起(管理员,学生发起 X/T/R)不被 URL 层拦截,由业务层统一返回 7004——这是 7004 可达性的前提。
 * POST /api/applications/{appId}/review 审核:URL 层已限 ADMIN(SecurityConfig),
 * 业务层 requireRole(ADMIN) 双重校验;通过后副作用同事务立即执行。
 */
@RestController
@RequestMapping("/api/applications")
public class ApplicationController {

    private final ApplicationSubmitService submitService;
    private final ApplicationService applicationService;
    private final ApplicationQueryService queryService;

    public ApplicationController(ApplicationSubmitService submitService,
                                 ApplicationService applicationService,
                                 ApplicationQueryService queryService) {
        this.submitService = submitService;
        this.applicationService = applicationService;
        this.queryService = queryService;
    }

    /**
     * 全量申请列表(FR-APP,D-13,审核台):仅管理员;status/type 可选筛选,分页 page 从 1 起。
     */
    @GetMapping
    public ApiResponse<PageResult<ApplicationListItemDto>> listAll(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String type,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(queryService.allApplications(status, type, page, size));
    }

    /**
     * 我的申请列表(FR-APP,D-13,申请中心):仅教师;status/type 可选筛选,分页 page 从 1 起。
     */
    @GetMapping("/my")
    public ApiResponse<PageResult<ApplicationListItemDto>> listMine(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String type,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(queryService.myApplications(status, type, page, size));
    }

    /**
     * 提交申请(FR-APP,D-10):body 为 { type, payload };
     * 类型非法 7001,payload schema 校验缺失 7002,非教师发起 7004。
     */
    @PostMapping
    public ApiResponse<ApplicationSubmittedDto> submit(@RequestBody ApplicationSubmitRequest request) {
        return ApiResponse.ok(submitService.submit(request.type(), request.payload()));
    }

    /**
     * 撤回申请(申请中心,六类申请通用):仅申请人本人、仅待审核可撤;
     * 不存在/非本人 7007,已通过/已驳回/已撤回 7003。
     * 前端 ApplicationCenterView 的“撤回”按钮调用此接口。
     */
    @PostMapping("/{appId}/withdraw")
    public ApiResponse<ApplicationSubmittedDto> withdraw(@PathVariable String appId) {
        Application application = applicationService.withdrawCurrent(appId);
        return ApiResponse.ok(new ApplicationSubmittedDto(
                application.getAppId(), application.getType(), application.getStatus()));
    }

    /**
     * 我的场地占用(走查补齐):本人 Y 类申请产生的 ACTIVE 占用,供 C 类撤销下拉选择,
     * 替代原先无处查询只能手填 bookingId 的缺口;教师/学生可查,管理员 1005。
     */
    @GetMapping("/my-bookings")
    public ApiResponse<List<MyBookingDto>> myBookings() {
        return ApiResponse.ok(queryService.myBookings());
    }

    /**
     * 审核申请(FR-APP,D-11):body 为 { action, reason };仅管理员(URL 层 403 由 SecurityConfig 兜底)。
     * APPROVE → 副作用同事务执行(失败 7005 回滚);REJECT → 原因必填;终态再审核 7003,申请不存在 7007。
     */
    @PostMapping("/{appId}/review")
    public ApiResponse<ApplicationReviewedDto> review(@PathVariable String appId,
                                                      @RequestBody ApplicationReviewRequest request) {
        Application application = applicationService.review(appId, request.action(), request.reason());
        return ApiResponse.ok(new ApplicationReviewedDto(
                application.getAppId(),
                application.getType(),
                application.getStatus(),
                application.getReviewerId(),
                application.getRejectReason()));
    }
}
