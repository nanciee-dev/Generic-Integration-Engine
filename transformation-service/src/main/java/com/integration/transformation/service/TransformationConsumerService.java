package com.integration.transformation.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.integration.transformation.model.FailedRecord;
import com.integration.transformation.model.MappingProfile;
import com.integration.transformation.model.RawPayload;
import com.integration.transformation.model.TransformedRecord;
import com.integration.transformation.repository.FailedRecordRepository;
import com.integration.transformation.repository.MappingProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class TransformationConsumerService {

    private final MappingProfileRepository mappingProfileRepository;
    private final FailedRecordRepository failedRecordRepository;
    private final FormatConverterService formatConverterService;
    private final FieldMappingService fieldMappingService;
    private final ValidationService validationService;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${integration.kafka.topic.transformed-records}")
    private String transformedTopic;

    @KafkaListener(topics = "${integration.kafka.topic.raw-payloads}")
    public void consume(ConsumerRecord<String, String> record, Acknowledgment ack) {
        RawPayload payload = null;
        try {
            payload = objectMapper.readValue(record.value(), RawPayload.class);
            log.info("Consumed record {} from {}", payload.getRecordId(), payload.getSourceSystem());

            MappingProfile profile = lookupMappingProfile(payload.getMappingProfile());

            if (!profile.isActive()) {
                throw new IllegalStateException("Mapping profile is inactive: " + profile.getProfileName());
            }

            // Stage 1: Format conversion -> flat source map
            Map<String, String> sourceFlat = formatConverterService.toFlatMap(payload.getContent(), payload.getFormat());

            // Stage 2: Dynamic field mapping -> canonical flat map
            Map<String, String> targetFlat = fieldMappingService.applyMapping(sourceFlat, profile);

            // Stage 3: Business/validation rules
            ValidationService.ValidationResult validation = validationService.validate(targetFlat, profile);
            if (!validation.valid) {
                throw new ValidationFailedException(String.join("; ", validation.errors));
            }

            // Stage 4: Build canonical JSON and publish downstream
            JsonNode canonicalTree = formatConverterService.unflatten(targetFlat);
            String canonicalJson = formatConverterService.toJson(canonicalTree);

            TransformedRecord transformed = TransformedRecord.builder()
                    .recordId(payload.getRecordId())
                    .sourceSystem(payload.getSourceSystem())
                    .mappingProfile(payload.getMappingProfile())
                    .canonicalJson(canonicalJson)
                    .status("TRANSFORMED")
                    .build();

            kafkaTemplate.send(transformedTopic, transformed.getRecordId(), objectMapper.writeValueAsString(transformed));
            log.info("Record {} transformed and published to {}", payload.getRecordId(), transformedTopic);

            ack.acknowledge();

        } catch (Exception e) {
            log.error("Transformation failed for record {}: {}",
                    payload != null ? payload.getRecordId() : "UNKNOWN", e.getMessage());
            saveToErrorQueue(payload, record.value(), e);
            ack.acknowledge(); // don't block the partition; failure is durably recorded instead
        }
    }

    /**
     * Small helper, not inlined as a lambda in consume(), to avoid the
     * "local variable must be effectively final" compile error — the
     * lambda in orElseThrow() can't capture a reassignable variable like
     * the outer `payload`, so we pass in the already-extracted String
     * instead, which itself never changes once passed to this method.
     */
    private MappingProfile lookupMappingProfile(String mappingProfileName) {
        return mappingProfileRepository.findById(mappingProfileName)
                .orElseThrow(() -> new IllegalStateException(
                        "No mapping profile found: " + mappingProfileName));
    }

    private void saveToErrorQueue(RawPayload payload, String rawMessage, Exception e) {
        FailedRecord failed = new FailedRecord();
        failed.setRecordId(payload != null ? payload.getRecordId() : java.util.UUID.randomUUID().toString());
        failed.setSourceSystem(payload != null ? payload.getSourceSystem() : "UNKNOWN");
        failed.setMappingProfile(payload != null ? payload.getMappingProfile() : "UNKNOWN");
        failed.setStageFailed(e instanceof ValidationFailedException ? "VALIDATION" : "MAPPING_OR_CONVERSION");
        failed.setOriginalContent(rawMessage);
        failed.setErrorMessage(e.getMessage());
        failed.setStatus("PENDING");
        failed.setFailedAt(Instant.now());
        failedRecordRepository.save(failed);
    }

    static class ValidationFailedException extends RuntimeException {
        ValidationFailedException(String message) {
            super(message);
        }
    }
}
