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
        return record(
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
        AuditLog log = new AuditLog();
        log.setAction(action);
        log.setEntityName(entityName);
        log.setEntityId(entityId);
        log.setPerformedBy(performedBy != null && !performedBy.isBlank() ? performedBy : "SYSTEM");
        log.setOldValues(oldValues);
        log.setNewValues(newValues);
        return auditLogRepository.save(log);
    }
}
