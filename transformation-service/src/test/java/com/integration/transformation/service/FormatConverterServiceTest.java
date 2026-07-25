package com.integration.transformation.service;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class FormatConverterServiceTest {

    private final FormatConverterService converter = new FormatConverterService();

    @Test
    void csvToFlatMap_parsesHeaderAndFirstRow() throws Exception {
        String csv = "PolicyNo,CustomerName,DOB\nPOL-123456,John Doe,1990-05-14";
        Map<String, String> result = converter.toFlatMap(csv, "CSV");

        assertEquals("POL-123456", result.get("PolicyNo"));
        assertEquals("John Doe", result.get("CustomerName"));
        assertEquals("1990-05-14", result.get("DOB"));
    }

    @Test
    void jsonToFlatMap_flattensNestedObjects() throws Exception {
        String json = "{\"policyNo\":\"POL-123456\",\"customer\":{\"name\":\"John Doe\"}}";
        Map<String, String> result = converter.toFlatMap(json, "JSON");

        assertEquals("POL-123456", result.get("policyNo"));
        assertEquals("John Doe", result.get("customer.name"));
    }

    @Test
    void xmlToFlatMap_parsesSimpleElements() throws Exception {
        String xml = "<record><policyNo>POL-123456</policyNo><customerName>John Doe</customerName></record>";
        Map<String, String> result = converter.toFlatMap(xml, "XML");

        assertEquals("POL-123456", result.get("policyNo"));
        assertEquals("John Doe", result.get("customerName"));
    }

    @Test
    void unflatten_rebuildsNestedStructureFromDotNotation() throws Exception {
        Map<String, String> flat = Map.of(
                "policy_number", "POL-123456",
                "customer.full_name", "John Doe"
        );

        var tree = converter.unflatten(flat);
        String json = converter.toJson(tree);

        assertTrue(json.contains("\"policy_number\":\"POL-123456\""));
        assertTrue(json.contains("\"full_name\":\"John Doe\""));
    }

    @Test
    void unsupportedFormat_throwsException() {
        assertThrows(IllegalArgumentException.class, () -> converter.toFlatMap("data", "PDF"));
    }
}
