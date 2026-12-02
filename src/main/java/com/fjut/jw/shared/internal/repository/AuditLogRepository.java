package com.fjut.jw.shared.internal.repository;

import com.fjut.jw.shared.internal.model.AuditLog;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {
}
