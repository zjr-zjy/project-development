package com.fjut.jw.shared.internal.web.dto;

import java.time.LocalDateTime;

/** 审计日志条目(管理员查询视图):@Audited 埋点记录,只读不可改删 */
public record AuditLogListItemDto(
        Long id,
        Long operatorId,
        String action,
        String objectType,
        Long objectId,
        String result,
        String detail,
        String ip,
        LocalDateTime operatedAt) {
}
