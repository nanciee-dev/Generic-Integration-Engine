package com.integration.transformation.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.integration.transformation.model.MappingProfile;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Applies a MappingProfile's fieldMappingJson to translate source field
 * names into the engine's canonical target field names.
 * Because the mapping lives in the DB (MappingProfile), onboarding a new
 * source system is a config change, not a code change.
 */
@Service
public class FieldMappingService {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @SuppressWarnings("unchecked")
    public Map<String, String> applyMapping(Map<String, String> sourceFlat, MappingProfile profile) throws Exception {
        Map<String, String> fieldMapping = objectMapper.readValue(profile.getFieldMappingJson(), Map.class);

        Map<String, String> targetFlat = new LinkedHashMap<>();
        for (Map.Entry<String, String> mapping : fieldMapping.entrySet()) {
            String sourceField = mapping.getKey();
            String targetField = mapping.getValue();
            if (sourceFlat.containsKey(sourceField)) {
                targetFlat.put(targetField, sourceFlat.get(sourceField));
            }
        }
        return targetFlat;
    }
}
