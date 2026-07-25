package com.integration.ingestion.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.fasterxml.jackson.dataformat.csv.CsvMapper;
import com.fasterxml.jackson.dataformat.csv.CsvSchema;
import com.integration.ingestion.model.RawPayload;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class IngestionProducerService {

    private final KafkaTemplate<String, String> kafkaTemplate;
    // .registerModule(new JavaTimeModule()) is required because RawPayload has
    // an Instant field (receivedAt) — a manually-created ObjectMapper doesn't
    // know how to serialize java.time types unless this module is registered.
    // Spring's auto-configured ObjectMapper (used for REST responses) does this
    // automatically, but this one is created by hand for Kafka message bodies.
    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
    private final CsvMapper csvMapper = new CsvMapper();

    @Value("${integration.kafka.topic.raw-payloads}")
    private String rawPayloadsTopic;

    /**
     * Splits a multi-row CSV file into one single-row CSV "content" string per
     * data row (header + that row), so each row becomes its own RawPayload and
     * flows through the pipeline as an independent record. Uses a real CSV
     * parser (not naive line-splitting) so quoted fields containing commas or
     * newlines are handled correctly.
     *
     * Returns an empty list if the content isn't parseable as CSV with a header.
     */
    public List<String> splitCsvRows(String content) throws Exception {
        List<String> rows = new ArrayList<>();

        CsvSchema readSchema = CsvSchema.emptySchema().withHeader();
        var it = csvMapper.readerFor(Map.class).with(readSchema).readValues(content);

        List<String> headerColumns = null;
        while (it.hasNext()) {
            @SuppressWarnings("unchecked")
            Map<String, String> row = (Map<String, String>) it.next();

            if (headerColumns == null) {
                headerColumns = new ArrayList<>(row.keySet());
            }

            CsvSchema.Builder writeSchemaBuilder = CsvSchema.builder();
            for (String col : headerColumns) {
                writeSchemaBuilder.addColumn(col);
            }
            CsvSchema writeSchema = writeSchemaBuilder.build().withHeader();

            String singleRowCsv = csvMapper.writer(writeSchema).writeValueAsString(row);
            rows.add(singleRowCsv);
        }

        return rows;
    }

    /**
     * Basic structural validation before publishing.
     * Deep business validation happens in the Transformation Service.
     */
    public RawPayload validate(String content, String format, String sourceSystem, String mappingProfile) {
        RawPayload.RawPayloadBuilder builder = RawPayload.builder()
                .recordId(UUID.randomUUID().toString())
                .sourceSystem(sourceSystem)
                .format(format.toUpperCase())
                .content(content)
                .mappingProfile(mappingProfile)
                .receivedAt(Instant.now());

        if (content == null || content.isBlank()) {
            builder.status("REJECTED").rejectionReason("Empty payload");
            return builder.build();
        }

        boolean formatOk = switch (format.toUpperCase()) {
            case "JSON" -> isLikelyJson(content);
            case "XML", "SOAP" -> isLikelyXml(content);
            case "CSV", "TXT" -> true; // structural check deferred to transformation stage
            default -> false;
        };

        if (!formatOk) {
            builder.status("REJECTED").rejectionReason("Content does not match declared format: " + format);
        } else {
            builder.status("VALIDATED");
        }

        return builder.build();
    }

    public void publish(RawPayload payload) {
        try {
            String json = objectMapper.writeValueAsString(payload);
            kafkaTemplate.send(rawPayloadsTopic, payload.getRecordId(), json);
            log.info("Published record {} from source {} to topic {}",
                    payload.getRecordId(), payload.getSourceSystem(), rawPayloadsTopic);
        } catch (Exception e) {
            log.error("Failed to publish record {}: {}", payload.getRecordId(), e.getMessage(), e);
            throw new RuntimeException("Kafka publish failed", e);
        }
    }

    private boolean isLikelyJson(String content) {
        String trimmed = content.trim();
        return trimmed.startsWith("{") || trimmed.startsWith("[");
    }

    private boolean isLikelyXml(String content) {
        return content.trim().startsWith("<");
    }
}
