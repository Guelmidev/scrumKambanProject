package com.agileorganizer.sprint;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SprintRepository extends JpaRepository<Sprint, UUID> {

    List<Sprint> findByProjectIdOrderByStartDateDesc(UUID projectId);

    Optional<Sprint> findByProjectIdAndStatus(UUID projectId, SprintStatus status);

    boolean existsByProjectIdAndStatus(UUID projectId, SprintStatus status);

    List<Sprint> findTop3ByProjectIdAndStatusOrderByClosedAtDesc(UUID projectId, SprintStatus status);
}
