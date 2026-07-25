package com.integration.transformation.model;

import lombok.Data;

@Data
public class RawPayload {
    private String recordId;
    private String sourceSystem;
    private String format;
    private String content;
    private String mappingProfile;
    private String receivedAt;
    private String status;
    private String rejectionReason;
}
