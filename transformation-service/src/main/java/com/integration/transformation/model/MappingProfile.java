package com.integration.transformation.model;

import jakarta.persistence.*;
import lombok.Data;

/**
 * A mapping profile defines how one source system's fields map onto
 * the engine's canonical output schema, plus which validation/business
 * rules apply. This is what makes field mapping "dynamic" — profiles
 * are data, not code, so a new partner integration = a new DB row,
 * not a new deployment.
 *
 * fieldMappingJson example:
 * { "policyNo": "policy_number", "custName": "customer.full_name", "dob": "customer.date_of_birth" }
 *
 * validationRulesJson example:
 * { "policy_number": "required|regex:^POL-[0-9]{6}$", "customer.date_of_birth": "required|date" }
 */
@Entity
@Table(name = "mapping_profile")
@Data
public class MappingProfile {

    @Id
    private String profileName; // e.g. "partnerA-claims-v1"

    @Column(nullable = false)
    private String sourceFormat; // CSV | JSON | XML

    @Column(nullable = false)
    private String targetFormat; // canonical output format, usually JSON

    @Lob
    @Column(nullable = false)
    private String fieldMappingJson;

    @Lob
    private String validationRulesJson;

    @Column(nullable = false)
    private boolean active = true;

    private String description;
}
