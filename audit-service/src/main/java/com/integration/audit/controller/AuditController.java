package com.integration.audit.controller;

import com.integration.audit.model.AuditLog;
import com.integration.audit.repository.AuditLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/audit")
@RequiredArgsConstructor
@CrossOrigin(origins = "*") // tighten in production; open for local dashboard dev
public class AuditController {

    private final AuditLogRepository repository;

    @GetMapping("/logs")
    public List<AuditLog> allLogs() {
        return repository.findAll();
    }

    @GetMapping("/logs/record/{recordId}")
    public List<AuditLog> byRecord(@PathVariable String recordId) {
        return repository.findByRecordId(recordId);
    }

    @GetMapping("/logs/source/{sourceSystem}")
    public List<AuditLog> bySource(@PathVariable String sourceSystem) {
        return repository.findBySourceSystem(sourceSystem);
    }

    @GetMapping("/logs/status/{status}")
    public List<AuditLog> byStatus(@PathVariable String status) {
        return repository.findByStatus(status);
    }

    /** Dashboard summary widget: counts grouped by status (DELIVERED, FAILED, etc). */
    @GetMapping("/summary")
    public Map<String, Long> summary() {
        return repository.countByStatus().stream()
                .collect(Collectors.toMap(
                        AuditLogRepository.StatusCount::getStatus,
                        AuditLogRepository.StatusCount::getCount));
    }

    @GetMapping("/health")
    public String health() {
        return "audit-service is up";
    }
}
