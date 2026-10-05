package com.attendance.service;

import com.attendance.model.AuditLog;
import com.attendance.model.User;
import com.attendance.repository.AuditLogRepository;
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
                performedBy != null ? performedBy.getTenantId() : null,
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
                .tenantId(tenantId)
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
