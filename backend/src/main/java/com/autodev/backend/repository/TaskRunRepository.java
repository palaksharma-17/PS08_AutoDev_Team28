package com.autodev.backend.repository;

import com.autodev.backend.model.RunStatus;
import com.autodev.backend.model.TaskRun;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface TaskRunRepository extends JpaRepository<TaskRun, Long> {
    List<TaskRun> findByProjectIdOrderByCreatedAtDesc(Long projectId);
    List<TaskRun> findAllByOrderByCreatedAtDesc();
    List<TaskRun> findByProjectIdAndTaskKeyAndTaskContentHashAndStatusIn(
            Long projectId, String taskKey, String taskContentHash, Collection<RunStatus> statuses);
    List<TaskRun> findByStatusIn(Collection<RunStatus> statuses);
    List<TaskRun> findByProjectIdAndStatusIn(Long projectId, Collection<RunStatus> statuses);
}
