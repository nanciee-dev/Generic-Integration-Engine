package com.integration.audit.model;

import jakarta.persistence.*;
import lombok.Data;

import java.time.Instant;

@Entity
@Table(name = "audit_log", indexes = {
        @Index(name = "idx_audit_record_id", columnList = "recordId"),
        @Index(name = "idx_audit_source_system", columnList = "sourceSystem"),
        @Index(name = "idx_audit_status", columnList = "status")
})
@Data
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String recordId;

    private String sourceSystem;
    private String mappingProfile;

    @Column(nullable = false)
    private String stage;   // INGESTION | TRANSFORMATION | ROUTING

    @Column(nullable = false)
    private String status;  // RECEIVED | TRANSFORMED | DELIVERED | FAILED | SKIPPED_DUPLICATE

    @Lob
    private String detail;

    @Column(nullable = false)
    private Instant recordedAt;
}
