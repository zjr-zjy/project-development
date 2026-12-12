package com.fjut.jw.shared.internal.web;

import com.fjut.jw.shared.common.ApiResponse;
import com.fjut.jw.shared.common.PageResult;
import com.fjut.jw.shared.internal.application.AuditQueryService;
import com.fjut.jw.shared.internal.web.dto.AuditLogListItemDto;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 审计日志查询接口(2026-12-12 拍板补齐):GET /api/audit-logs 仅管理员。
 * 审计埋点(@Audited)此前只入库无查询出口,本接口提供只读分页查询,
 * action/objectType 可选筛选;日志本身只追加,接口不提供修改/删除。
 */
@RestController
@RequestMapping("/api/audit-logs")
@PreAuthorize("hasRole('ADMIN')")
public class AuditController {

    private final AuditQueryService auditQueryService;

    public AuditController(AuditQueryService auditQueryService) {
        this.auditQueryService = auditQueryService;
    }

    @GetMapping
    public ApiResponse<PageResult<AuditLogListItemDto>> list(
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String objectType,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(auditQueryService.list(action, objectType, page, size));
    }
}
