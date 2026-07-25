package com.integration.ingestion.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class IngestionProducerServiceTest {

    // KafkaTemplate isn't needed for this method, so null is fine here.
    private final IngestionProducerService service = new IngestionProducerService(null);

    @Test
    void splitCsvRows_multiRowFile_producesOneEntryPerDataRow() throws Exception {
        String csv = """
                PolicyNo,CustomerName,DOB,ClaimAmount
                POL-111111,Alice Wong,1991-02-10,1200.00
                POL-222222,Bob Martin,1987-09-23,3400.50
                POL-333333,Carla Reyes,1995-12-01,890.25
                """;

        List<String> rows = service.splitCsvRows(csv);

        assertEquals(3, rows.size(), "Should produce one entry per data row, not just the first row");
        assertTrue(rows.get(0).contains("POL-111111"));
        assertTrue(rows.get(1).contains("POL-222222"));
        assertTrue(rows.get(2).contains("POL-333333"));

        // Each split row must still carry its own header line, since downstream
        // format conversion expects header + one data row per record.
        assertTrue(rows.get(1).contains("PolicyNo"));
    }

    @Test
    void splitCsvRows_singleRowFile_producesOneEntry() throws Exception {
        String csv = "PolicyNo,CustomerName\nPOL-999999,Test User\n";

        List<String> rows = service.splitCsvRows(csv);

        assertEquals(1, rows.size());
        assertTrue(rows.get(0).contains("POL-999999"));
    }

    @Test
    void splitCsvRows_headerOnlyNoDataRows_producesEmptyList() throws Exception {
        String csv = "PolicyNo,CustomerName\n";

        List<String> rows = service.splitCsvRows(csv);

        assertTrue(rows.isEmpty());
    }
}
