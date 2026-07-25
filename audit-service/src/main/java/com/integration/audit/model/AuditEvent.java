package com.integration.audit.model;

import lombok.Data;

@Data
public class AuditEvent {
    private String recordId;
    private String sourceSystem;
    private String mappingProfile;
    private String stage;
    private String status;
    private String detail;
    private String timestamp;
}
