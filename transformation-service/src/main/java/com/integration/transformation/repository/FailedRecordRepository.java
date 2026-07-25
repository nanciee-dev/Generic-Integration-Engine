package com.integration.transformation.repository;

import com.integration.transformation.model.FailedRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FailedRecordRepository extends JpaRepository<FailedRecord, String> {
    List<FailedRecord> findByStatus(String status);
}
