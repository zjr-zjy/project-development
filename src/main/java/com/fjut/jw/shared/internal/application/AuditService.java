package com.fjut.jw.shared.internal.application;

import com.fjut.jw.shared.audit.AuditApi;
import com.fjut.jw.shared.audit.AuditCommand;
import com.fjut.jw.shared.internal.model.AuditLog;
import com.fjut.jw.shared.internal.repository.AuditLogRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 审计写入实现。独立事务:主业务回滚不影响审计落库;审计失败只记应用日志,不影响主流程。
 */
@Service
public class AuditService implements AuditApi {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);

    private final AuditLogRepository repository;

    public AuditService(AuditLogRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(AuditCommand command) {
        try {
            AuditLog entry = new AuditLog();
            entry.setOperatorId(command.operatorId());
            entry.setAction(command.action());
            entry.setObjectType(command.objectType());
            entry.setObjectId(command.objectId());
            entry.setResult(command.result());
            entry.setDetail(truncate(command.detail(), 500));
            entry.setIp(truncate(command.ip(), 64));
            repository.save(entry);
        } catch (Exception e) {
            // 审计失败不抛出,避免影响主业务
            log.error("审计日志写入失败: action={}, operator={}", command.action(), command.operatorId(), e);
        }
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() > max ? value.substring(0, max) : value;
    }
}
