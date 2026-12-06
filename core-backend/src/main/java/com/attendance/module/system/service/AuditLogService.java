package com.attendance.module.system.service;

import com.attendance.module.auth.model.User;
import com.attendance.module.system.model.AuditLog;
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
        String label = (performedBy != null && performedBy.getEmail() != null && !performedBy.getEmail().isBlank())
                ? performedBy.getEmail()
                : "SYSTEM";
        AuditLog log = AuditLog.builder()
                .action(action)
                .entityName(entityName)
                .entityId(entityId)
                .performedByUserId(performedBy != null ? performedBy.getId() : null)
                .performedByLabel(label)
                .oldValues(AuditLog.normalizeJsonValue(oldValues))
                .newValues(AuditLog.normalizeJsonValue(newValues))
                .build();
        return auditLogRepository.save(log);
    }

    public AuditLog record(
            String action,
            String entityName,
            Long entityId,
            String performedBy,
            String oldValues,
            String newValues) {
        String label = (performedBy != null && !performedBy.isBlank()) ? performedBy : "SYSTEM";
        AuditLog log = AuditLog.builder()
                .action(action)
                .entityName(entityName)
                .entityId(entityId)
                .performedByUserId(null)
                .performedByLabel(label)
                .oldValues(AuditLog.normalizeJsonValue(oldValues))
                .newValues(AuditLog.normalizeJsonValue(newValues))
                .build();
        return auditLogRepository.save(log);
    }
}
