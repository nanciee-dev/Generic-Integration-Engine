package com.integration.routing.model;

import lombok.Data;

@Data
public class TransformedRecord {
    private String recordId;
    private String sourceSystem;
    private String mappingProfile;
    private String canonicalJson;
    private String status;
}
