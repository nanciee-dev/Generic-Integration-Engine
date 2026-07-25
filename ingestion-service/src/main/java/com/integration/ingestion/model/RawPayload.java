package com.integration.ingestion.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * Envelope wrapping every inbound record before it hits Kafka.
 * The Transformation Service consumes this exact shape.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RawPayload {

    private String recordId;       // UUID generated at ingestion
    private String sourceSystem;   // e.g. "PARTNER_A", "CLAIMS_PORTAL"
    private String format;         // CSV | JSON | XML | SOAP | TXT
    private String content;        // raw content as string (base64 if binary)
    private String mappingProfile; // which mapping config to apply downstream
    private Instant receivedAt;
    private String status;         // RECEIVED, VALIDATED, REJECTED
    private String rejectionReason;
}
