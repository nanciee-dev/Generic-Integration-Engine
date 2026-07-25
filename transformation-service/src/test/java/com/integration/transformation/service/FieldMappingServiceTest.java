package com.integration.transformation.service;

import com.integration.transformation.model.MappingProfile;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class FieldMappingServiceTest {

    private final FieldMappingService mappingService = new FieldMappingService();

    @Test
    void appliesMapping_translatesSourceFieldsToTargetFields() throws Exception {
        MappingProfile profile = new MappingProfile();
        profile.setFieldMappingJson("{\"PolicyNo\":\"policy_number\",\"CustomerName\":\"customer.full_name\"}");

        Map<String, String> source = Map.of(
                "PolicyNo", "POL-123456",
                "CustomerName", "John Doe",
                "IgnoredField", "should not appear"
        );

        Map<String, String> result = mappingService.applyMapping(source, profile);

        assertEquals("POL-123456", result.get("policy_number"));
        assertEquals("John Doe", result.get("customer.full_name"));
        assertEquals(2, result.size()); // unmapped fields are dropped
    }

    @Test
    void missingSourceField_isSkippedNotErrored() throws Exception {
        MappingProfile profile = new MappingProfile();
        profile.setFieldMappingJson("{\"PolicyNo\":\"policy_number\",\"Missing\":\"target\"}");

        Map<String, String> source = Map.of("PolicyNo", "POL-123456");

        Map<String, String> result = mappingService.applyMapping(source, profile);

        assertEquals(1, result.size());
        assertFalse(result.containsKey("target"));
    }
}
