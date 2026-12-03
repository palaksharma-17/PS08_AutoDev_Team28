package com.autodev.backend.repository;

import com.autodev.backend.model.Project;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ProjectRepository extends JpaRepository<Project, Long> {
    Optional<Project> findByRepoOwnerAndRepoName(String repoOwner, String repoName);
}
