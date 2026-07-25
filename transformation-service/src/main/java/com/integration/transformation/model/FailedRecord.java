package com.integration.transformation.model;

import jakarta.persistence.*;
import lombok.Data;

import java.time.Instant;

/**
 * Error queue: records that failed conversion, mapping, or validation
 * land here instead of silently disappearing. Supports manual/automatic
 * reprocessing later.
 */
@Entity
@Table(name = "failed_record")
@Data
public class FailedRecord {

    @Id
    private String recordId;

    private String sourceSystem;
    private String mappingProfile;
    private String stageFailed; // CONVERSION | MAPPING | VALIDATION | ROUTING

    @Lob
    private String originalContent;

    @Lob
    private String errorMessage;

    private int retryCount = 0;
    private String status; // PENDING, RETRYING, RESOLVED, DEAD_LETTER
    private Instant failedAt;
    private Instant lastRetryAt;
}
