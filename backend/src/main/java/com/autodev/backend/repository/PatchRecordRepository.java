package com.autodev.backend.repository;

import com.autodev.backend.model.PatchRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PatchRecordRepository extends JpaRepository<PatchRecord, Long> {
    Optional<PatchRecord> findByRunId(Long runId);
}
