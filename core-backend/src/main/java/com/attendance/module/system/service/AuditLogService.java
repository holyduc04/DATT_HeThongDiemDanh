package com.attendance.module.system.service;

import com.attendance.module.system.model.AuditLog;
import com.attendance.module.auth.model.User;
import com.attendance.module.system.repository.AuditLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuditLogService {

    private final AuditLogRepository auditLogRepository;

    public AuditLog record(
            String action,
            String entityName,
            Long entityId,
            User performedBy,
            String oldValues,
            String newValues) {
        return recordForTenant(
                performedBy != null ? 1L : null,
                action,
                entityName,
                entityId,
                performedBy != null ? performedBy.getEmail() : null,
                oldValues,
                newValues);
    }

    public AuditLog record(
            String action,
            String entityName,
            Long entityId,
            String performedBy,
            String oldValues,
            String newValues) {
        return recordForTenant(null, action, entityName, entityId, performedBy, oldValues, newValues);
    }

    private AuditLog recordForTenant(
            Long tenantId,
            String action,
            String entityName,
            Long entityId,
            String performedBy,
            String oldValues,
            String newValues) {
        AuditLog log = AuditLog.builder()
                .action(action)
                .entityName(entityName)
                .entityId(entityId)
                .performedBy(performedBy != null && !performedBy.isBlank() ? performedBy : "SYSTEM")
                .oldValues(oldValues)
                .newValues(newValues)
                .build();
        return auditLogRepository.save(log);
    }
}
