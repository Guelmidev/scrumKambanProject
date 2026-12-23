package com.agileorganizer.sprint;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RetrospectiveNoteRepository extends JpaRepository<RetrospectiveNote, UUID> {

    @Query("SELECT r FROM RetrospectiveNote r JOIN FETCH r.owner WHERE r.sprint.id = :sprintId ORDER BY r.createdAt ASC")
    List<RetrospectiveNote> findBySprintIdWithOwnerOrderByCreatedAtAsc(@Param("sprintId") UUID sprintId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM RetrospectiveNote r WHERE r.id = :id")
    Optional<RetrospectiveNote> findByIdForUpdate(@Param("id") UUID id);
}
