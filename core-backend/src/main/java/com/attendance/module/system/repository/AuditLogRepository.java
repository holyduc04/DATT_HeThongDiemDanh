package com.attendance.module.system.repository;

import com.attendance.module.system.model.AuditLog;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {
    @Query("""
            SELECT a FROM AuditLog a
            WHERE (:action IS NULL OR LOWER(a.action) LIKE LOWER(CONCAT('%', :action, '%')))
              AND (:entityName IS NULL OR LOWER(a.entityName) LIKE LOWER(CONCAT('%', :entityName, '%')))
              AND (:performedBy IS NULL OR LOWER(a.performedByLabel) LIKE LOWER(CONCAT('%', :performedBy, '%')))
            ORDER BY a.createdAt DESC
            """)
    List<AuditLog> searchAuditLogs(
            @Param("action") String action,
            @Param("entityName") String entityName,
            @Param("performedBy") String performedBy,
            Pageable pageable);
}
