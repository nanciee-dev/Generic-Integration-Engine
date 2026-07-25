package com.integration.routing.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.integration.routing.model.AuditEvent;
import com.integration.routing.model.TransformedRecord;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Slf4j
@Service
@RequiredArgsConstructor
public class RoutingConsumerService {

    private final DeliveryService deliveryService;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${integration.kafka.topic.audit-events}")
    private String auditEventsTopic;

    @KafkaListener(topics = "${integration.kafka.topic.transformed-records}")
    public void consume(ConsumerRecord<String, String> record, Acknowledgment ack) {
        TransformedRecord transformed = null;
        try {
            transformed = objectMapper.readValue(record.value(), TransformedRecord.class);

            if (deliveryService.alreadyDelivered(transformed.getRecordId())) {
                log.info("Record {} already delivered, skipping (idempotency hit)", transformed.getRecordId());
                publishAudit(transformed, "SKIPPED_DUPLICATE", "Already delivered previously");
                ack.acknowledge();
                return;
            }

            deliveryService.deliver(transformed.getRecordId(), transformed.getMappingProfile(), transformed.getCanonicalJson());
            publishAudit(transformed, "DELIVERED", "Successfully delivered to downstream API");
            ack.acknowledge();

        } catch (Exception e) {
            log.error("Delivery failed for record {}: {}",
                    transformed != null ? transformed.getRecordId() : "UNKNOWN", e.getMessage());
            if (transformed != null) {
                publishAudit(transformed, "FAILED", e.getMessage());
            }
            // NOTE: after resilience4j retries are exhausted, this record's fate is
            // logged to audit as FAILED. A production build would also push it to
            // the transformation-service's error queue for manual/automatic replay.
            ack.acknowledge();
        }
    }

    private void publishAudit(TransformedRecord record, String status, String detail) {
        try {
            AuditEvent event = AuditEvent.builder()
                    .recordId(record.getRecordId())
                    .sourceSystem(record.getSourceSystem())
                    .mappingProfile(record.getMappingProfile())
                    .stage("ROUTING")
                    .status(status)
                    .detail(detail)
                    .timestamp(Instant.now().toString())
                    .build();
            kafkaTemplate.send(auditEventsTopic, record.getRecordId(), objectMapper.writeValueAsString(event));
        } catch (Exception e) {
            log.error("Failed to publish audit event: {}", e.getMessage());
        }
    }
}
