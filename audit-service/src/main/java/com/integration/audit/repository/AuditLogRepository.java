package com.integration.audit.repository;

import com.integration.audit.model.AuditLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    List<AuditLog> findByRecordId(String recordId);

    List<AuditLog> findBySourceSystem(String sourceSystem);

    List<AuditLog> findByStatus(String status);

    @Query("SELECT a.status AS status, COUNT(a) AS count FROM AuditLog a GROUP BY a.status")
    List<StatusCount> countByStatus();

    interface StatusCount {
        String getStatus();
        Long getCount();
    }
}
