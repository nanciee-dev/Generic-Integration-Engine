package com.integration.ingestion.controller;

import com.integration.ingestion.model.RawPayload;
import com.integration.ingestion.service.IngestionProducerService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/ingest")
@RequiredArgsConstructor
@CrossOrigin(origins = "*") // tighten in production; open for local dashboard dev
public class IngestionController {

    private final IngestionProducerService producerService;

    /**
     * Upload a file (CSV, XML, JSON, TXT) for ingestion.
     * For CSV/TXT files with multiple data rows, each row is published as its
     * own independent record (its own recordId, its own trip through the
     * pipeline) rather than only the first row being processed.
     * Example: POST /api/v1/ingest/file?format=CSV&sourceSystem=PARTNER_A&mappingProfile=partnerA-claims-v1
     */
    @PostMapping(value = "/file", consumes = "multipart/form-data")
    public ResponseEntity<?> ingestFile(
            @RequestParam("file") MultipartFile file,
            @RequestParam String format,
            @RequestParam String sourceSystem,
            @RequestParam String mappingProfile) throws IOException {

        String content = new String(file.getBytes(), StandardCharsets.UTF_8);

        if ("CSV".equalsIgnoreCase(format) || "TXT".equalsIgnoreCase(format)) {
            return ingestCsvRows(content, format, sourceSystem, mappingProfile);
        }

        return processAndRespond(content, format, sourceSystem, mappingProfile);
    }

    /**
     * Splits a CSV/TXT file into one record per data row and publishes each
     * independently. If the file only has one row, behaves the same as before.
     */
    private ResponseEntity<?> ingestCsvRows(String content, String format, String sourceSystem, String mappingProfile) {
        List<String> rows;
        try {
            rows = producerService.splitCsvRows(content);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of(
                    "status", "REJECTED",
                    "reason", "Could not parse CSV: " + e.getMessage()
            ));
        }

        if (rows.isEmpty()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of(
                    "status", "REJECTED",
                    "reason", "CSV file has a header but no data rows"
            ));
        }

        List<Map<String, String>> results = new ArrayList<>();
        int accepted = 0;
        int rejected = 0;

        for (String rowCsv : rows) {
            RawPayload payload = producerService.validate(rowCsv, format, sourceSystem, mappingProfile);
            if ("REJECTED".equals(payload.getStatus())) {
                rejected++;
                results.add(Map.of("recordId", payload.getRecordId(), "status", "REJECTED",
                        "reason", payload.getRejectionReason()));
            } else {
                producerService.publish(payload);
                accepted++;
                results.add(Map.of("recordId", payload.getRecordId(), "status", "ACCEPTED"));
            }
        }

        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of(
                "totalRows", rows.size(),
                "accepted", accepted,
                "rejected", rejected,
                "records", results
        ));
    }

    /**
     * Push a raw payload directly via REST (JSON/XML body as string).
     * Example: POST /api/v1/ingest/payload?format=JSON&sourceSystem=CLAIMS_PORTAL&mappingProfile=claims-v2
     */
    @PostMapping(value = "/payload", consumes = "text/plain")
    public ResponseEntity<?> ingestPayload(
            @RequestBody String content,
            @RequestParam String format,
            @RequestParam String sourceSystem,
            @RequestParam String mappingProfile) {

        return processAndRespond(content, format, sourceSystem, mappingProfile);
    }

    private ResponseEntity<?> processAndRespond(String content, String format, String sourceSystem, String mappingProfile) {
        RawPayload payload = producerService.validate(content, format, sourceSystem, mappingProfile);

        if ("REJECTED".equals(payload.getStatus())) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of(
                    "recordId", payload.getRecordId(),
                    "status", "REJECTED",
                    "reason", payload.getRejectionReason()
            ));
        }

        producerService.publish(payload);

        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of(
                "recordId", payload.getRecordId(),
                "status", "ACCEPTED",
                "message", "Payload queued for transformation"
        ));
    }

    @GetMapping("/health")
    public ResponseEntity<String> health() {
        return ResponseEntity.ok("ingestion-service is up");
    }
}
