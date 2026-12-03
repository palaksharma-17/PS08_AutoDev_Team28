package com.autodev.backend.repository;

import com.autodev.backend.model.TaskItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TaskItemRepository extends JpaRepository<TaskItem, Long> {
    List<TaskItem> findByProjectIdOrderByPriorityAscTaskKeyAsc(Long projectId);
    Optional<TaskItem> findByProjectIdAndTaskKey(Long projectId, String taskKey);
}
