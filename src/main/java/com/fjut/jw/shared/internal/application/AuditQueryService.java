package com.fjut.jw.shared.internal.application;

import com.fjut.jw.shared.internal.model.AuditLog;
import com.fjut.jw.shared.internal.repository.AuditLogRepository;
import com.fjut.jw.shared.internal.web.dto.AuditLogListItemDto;
import com.fjut.jw.shared.common.PageResult;
import com.fjut.jw.shared.security.CurrentUserService;
import com.fjut.jw.shared.security.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.function.Predicate;

/**
 * 审计日志查询服务(2026-12-12 拍板补齐):埋点(@Audited + AuditLogAspect)入库后
 * 此前无查询出口,现提供管理员只读查询。action/objectType 精确筛选在内存分页前过滤,
 * 按操作时间倒序;分页口径与申请查询一致(page 从 1 起,size 上限 100)。
 */
@Service
public class AuditQueryService {

    private final AuditLogRepository auditLogRepository;
    private final CurrentUserService currentUserService;

    public AuditQueryService(AuditLogRepository auditLogRepository,
                             CurrentUserService currentUserService) {
        this.auditLogRepository = auditLogRepository;
        this.currentUserService = currentUserService;
    }

    /** 审计日志分页查询:仅管理员;action/objectType 可选精确筛选 */
    @Transactional(readOnly = true)
    public PageResult<AuditLogListItemDto> list(String action, String objectType, int page, int size) {
        currentUserService.requireRole(Role.ADMIN);
        Predicate<AuditLog> byAction = (action == null || action.isBlank())
                ? log -> true
                : log -> action.equals(log.getAction());
        Predicate<AuditLog> byType = (objectType == null || objectType.isBlank())
                ? log -> true
                : log -> objectType.equals(log.getObjectType());
        List<AuditLogListItemDto> filtered = auditLogRepository.findAll().stream()
                .filter(byAction)
                .filter(byType)
                .sorted((a, b) -> {
                    int byTime = b.getOperatedAt().compareTo(a.getOperatedAt());
                    return byTime != 0 ? byTime : b.getId().compareTo(a.getId());
                })
                .map(this::toDto)
                .toList();
        int safeSize = Math.max(1, Math.min(size, 100));
        int safePage = Math.max(1, page);
        int fromIndex = Math.min((safePage - 1) * safeSize, filtered.size());
        int toIndex = Math.min(fromIndex + safeSize, filtered.size());
        return new PageResult<>(filtered.subList(fromIndex, toIndex), filtered.size(), safePage, safeSize);
    }

    private AuditLogListItemDto toDto(AuditLog log) {
        return new AuditLogListItemDto(
                log.getId(),
                log.getOperatorId(),
                log.getAction(),
                log.getObjectType(),
                log.getObjectId(),
                log.getResult(),
                log.getDetail(),
                log.getIp(),
                log.getOperatedAt());
    }
}
