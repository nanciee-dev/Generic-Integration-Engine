package com.integration.transformation.service;

import com.integration.transformation.model.MappingProfile;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ValidationServiceTest {

    private final ValidationService validationService = new ValidationService();

    private MappingProfile profileWithRules(String rulesJson) {
        MappingProfile profile = new MappingProfile();
        profile.setValidationRulesJson(rulesJson);
        return profile;
    }

    @Test
    void requiredFieldMissing_failsValidation() throws Exception {
        MappingProfile profile = profileWithRules("{\"policy_number\":\"required\"}");
        Map<String, String> data = Map.of();

        ValidationService.ValidationResult result = validationService.validate(data, profile);

        assertFalse(result.valid);
        assertTrue(result.errors.get(0).contains("policy_number"));
    }

    @Test
    void validPolicyNumberRegex_passes() throws Exception {
        MappingProfile profile = profileWithRules("{\"policy_number\":\"required|regex:^POL-[0-9]{6}$\"}");
        Map<String, String> data = Map.of("policy_number", "POL-123456");

        ValidationService.ValidationResult result = validationService.validate(data, profile);

        assertTrue(result.valid);
    }

    @Test
    void invalidPolicyNumberRegex_fails() throws Exception {
        MappingProfile profile = profileWithRules("{\"policy_number\":\"required|regex:^POL-[0-9]{6}$\"}");
        Map<String, String> data = Map.of("policy_number", "BADFORMAT");

        ValidationService.ValidationResult result = validationService.validate(data, profile);

        assertFalse(result.valid);
    }

    @Test
    void invalidDate_fails() throws Exception {
        MappingProfile profile = profileWithRules("{\"dob\":\"date\"}");
        Map<String, String> data = Map.of("dob", "14-05-1990"); // wrong format

        ValidationService.ValidationResult result = validationService.validate(data, profile);

        assertFalse(result.valid);
    }

    @Test
    void nonNumericAmount_fails() throws Exception {
        MappingProfile profile = profileWithRules("{\"claim_amount\":\"numeric\"}");
        Map<String, String> data = Map.of("claim_amount", "not-a-number");

        ValidationService.ValidationResult result = validationService.validate(data, profile);

        assertFalse(result.valid);
    }

    @Test
    void noRulesConfigured_alwaysValid() throws Exception {
        MappingProfile profile = profileWithRules(null);
        ValidationService.ValidationResult result = validationService.validate(Map.of(), profile);

        assertTrue(result.valid);
    }
}
