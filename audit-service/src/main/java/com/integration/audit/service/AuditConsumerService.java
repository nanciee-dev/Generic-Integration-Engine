package com.integration.audit.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.integration.audit.model.AuditEvent;
import com.integration.audit.model.AuditLog;
import com.integration.audit.repository.AuditLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuditConsumerService {

    private final AuditLogRepository repository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @KafkaListener(topics = "${integration.kafka.topic.audit-events}")
    public void consume(ConsumerRecord<String, String> record, Acknowledgment ack) {
        try {
            AuditEvent event = objectMapper.readValue(record.value(), AuditEvent.class);

            AuditLog log = new AuditLog();
            log.setRecordId(event.getRecordId());
            log.setSourceSystem(event.getSourceSystem());
            log.setMappingProfile(event.getMappingProfile());
            log.setStage(event.getStage());
            log.setStatus(event.getStatus());
            log.setDetail(event.getDetail());
            log.setRecordedAt(Instant.now());

            repository.save(log);
            ack.acknowledge();
        } catch (Exception e) {
            AuditConsumerService.log.error("Failed to persist audit event: {}", e.getMessage());
            ack.acknowledge(); // don't let one malformed event block the topic
        }
    }
}
