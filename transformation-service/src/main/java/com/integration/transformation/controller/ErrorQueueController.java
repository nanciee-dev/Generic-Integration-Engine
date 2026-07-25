package com.integration.transformation.controller;

import com.integration.transformation.model.FailedRecord;
import com.integration.transformation.repository.FailedRecordRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/v1/error-queue")
@RequiredArgsConstructor
@CrossOrigin(origins = "*") // tighten in production; open for local dashboard dev
public class ErrorQueueController {

    private final FailedRecordRepository repository;

    @GetMapping
    public List<FailedRecord> listPending() {
        return repository.findByStatus("PENDING");
    }

    @GetMapping("/all")
    public List<FailedRecord> listAll() {
        return repository.findAll();
    }

    /**
     * Marks a record for reprocessing. In a full build this would re-publish
     * the original content back onto the raw-payloads topic; here we expose
     * the hook and bump retry metadata so the dashboard can show retry history.
     */
    @PostMapping("/{recordId}/retry")
    public ResponseEntity<FailedRecord> retry(@PathVariable String recordId) {
        return repository.findById(recordId).map(record -> {
            record.setRetryCount(record.getRetryCount() + 1);
            record.setLastRetryAt(Instant.now());
            record.setStatus(record.getRetryCount() >= 5 ? "DEAD_LETTER" : "RETRYING");
            return ResponseEntity.ok(repository.save(record));
        }).orElse(ResponseEntity.notFound().build());
    }

    @PostMapping("/{recordId}/resolve")
    public ResponseEntity<FailedRecord> resolve(@PathVariable String recordId) {
        return repository.findById(recordId).map(record -> {
            record.setStatus("RESOLVED");
            return ResponseEntity.ok(repository.save(record));
        }).orElse(ResponseEntity.notFound().build());
    }
}
