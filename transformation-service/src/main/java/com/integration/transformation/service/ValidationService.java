package com.integration.transformation.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.integration.transformation.model.MappingProfile;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Rule syntax (pipe-delimited), stored per-field in validationRulesJson, e.g.:
 * "policy_number": "required|regex:^POL-[0-9]{6}$"
 * "customer.date_of_birth": "required|date"
 * Supported rules: required, date (yyyy-MM-dd), regex:<pattern>, numeric
 */
@Service
public class ValidationService {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private static final Pattern DATE_PATTERN = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");

    public static class ValidationResult {
        public boolean valid = true;
        public List<String> errors = new ArrayList<>();
    }

    @SuppressWarnings("unchecked")
    public ValidationResult validate(Map<String, String> targetFlat, MappingProfile profile) throws Exception {
        ValidationResult result = new ValidationResult();
        if (profile.getValidationRulesJson() == null || profile.getValidationRulesJson().isBlank()) {
            return result;
        }

        Map<String, String> rules = objectMapper.readValue(profile.getValidationRulesJson(), Map.class);

        for (Map.Entry<String, String> ruleEntry : rules.entrySet()) {
            String field = ruleEntry.getKey();
            String[] ruleParts = ruleEntry.getValue().split("\\|");
            String value = targetFlat.get(field);

            for (String rule : ruleParts) {
                if (rule.equals("required") && (value == null || value.isBlank())) {
                    result.valid = false;
                    result.errors.add(field + " is required");
                } else if (rule.equals("date") && value != null && !DATE_PATTERN.matcher(value).matches()) {
                    result.valid = false;
                    result.errors.add(field + " must be a valid date (yyyy-MM-dd)");
                } else if (rule.equals("numeric") && value != null && !value.matches("^-?\\d+(\\.\\d+)?$")) {
                    result.valid = false;
                    result.errors.add(field + " must be numeric");
                } else if (rule.startsWith("regex:") && value != null) {
                    String pattern = rule.substring("regex:".length());
                    if (!Pattern.matches(pattern, value)) {
                        result.valid = false;
                        result.errors.add(field + " does not match required pattern");
                    }
                }
            }
        }
        return result;
    }
}
