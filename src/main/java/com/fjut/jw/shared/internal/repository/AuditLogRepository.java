package com.fjut.jw.shared.internal.repository;

import com.fjut.jw.shared.internal.model.AuditLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    List<AuditLog> findByActionOrderByIdDesc(String action);
}
