package com.autodev.backend.repository;

import com.autodev.backend.model.ApprovalRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ApprovalRecordRepository extends JpaRepository<ApprovalRecord, Long> {
    List<ApprovalRecord> findByRunIdOrderByDecidedAtDesc(Long runId);
}
