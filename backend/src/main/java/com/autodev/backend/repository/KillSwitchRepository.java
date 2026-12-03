package com.autodev.backend.repository;

import com.autodev.backend.model.KillSwitch;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface KillSwitchRepository extends JpaRepository<KillSwitch, Long> {
    Optional<KillSwitch> findByScope(String scope);
}
