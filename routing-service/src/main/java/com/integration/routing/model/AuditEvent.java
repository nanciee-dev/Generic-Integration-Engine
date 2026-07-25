package com.integration.routing.model;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class AuditEvent {
    private String recordId;
    private String sourceSystem;
    private String mappingProfile;
    private String stage;       // ROUTING
    private String status;      // DELIVERED | FAILED | RETRYING
    private String detail;
    private String timestamp;
}
