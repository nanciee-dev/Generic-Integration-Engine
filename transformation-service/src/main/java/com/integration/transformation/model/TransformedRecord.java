package com.integration.transformation.model;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class TransformedRecord {
    private String recordId;
    private String sourceSystem;
    private String mappingProfile;
    private String canonicalJson; // final mapped + validated payload
    private String status;        // TRANSFORMED
}
