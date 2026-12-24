package com.agileorganizer.item;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BacklogItemRepository extends JpaRepository<BacklogItem, UUID>, JpaSpecificationExecutor<BacklogItem> {

    Optional<BacklogItem> findByIdAndDeletedAtIsNull(UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM BacklogItem b WHERE b.id = :id AND b.deletedAt IS NULL")
    Optional<BacklogItem> findByIdAndDeletedAtIsNullForUpdate(@Param("id") UUID id);

    List<BacklogItem> findByProjectId(UUID projectId);

    List<BacklogItem> findByProjectIdAndDeletedAtIsNullOrderByPositionAscCreatedAtAsc(UUID projectId);

    List<BacklogItem> findByProjectIdAndSprintIdAndDeletedAtIsNull(UUID projectId, UUID sprintId);

    List<BacklogItem> findByProjectIdAndSprintId(UUID projectId, UUID sprintId);

    List<BacklogItem> findByProjectIdAndStatusAndDeletedAtIsNull(UUID projectId, ItemStatus status);

    long countByProjectIdAndStatusAndDeletedAtIsNull(UUID projectId, ItemStatus status);

    long countByProjectIdAndSprintIdAndStatusAndDeletedAtIsNull(UUID projectId, UUID sprintId, ItemStatus status);

    @Query("""
            SELECT b FROM BacklogItem b
            JOIN FETCH b.project p
            JOIN FETCH p.team t
            LEFT JOIN FETCH b.assignee
            WHERE p.id IN :projectIds
              AND b.deletedAt IS NULL
              AND b.status <> com.agileorganizer.item.ItemStatus.DONE
            """)
    List<BacklogItem> findActiveItemsByProjectIds(@Param("projectIds") Collection<UUID> projectIds);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE BacklogItem b SET b.assignee = null WHERE b.project.team.id = :teamId AND b.assignee.id = :userId AND b.status <> com.agileorganizer.item.ItemStatus.DONE")
    int unassignActiveItemsForMember(@Param("teamId") UUID teamId, @Param("userId") UUID userId);
}
