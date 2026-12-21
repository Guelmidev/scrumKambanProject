package com.agileorganizer.item;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BacklogItemRepository extends JpaRepository<BacklogItem, UUID>, JpaSpecificationExecutor<BacklogItem> {

    Optional<BacklogItem> findByIdAndDeletedAtIsNull(UUID id);

    List<BacklogItem> findByProjectIdAndDeletedAtIsNullOrderByPositionAscCreatedAtAsc(UUID projectId);

    List<BacklogItem> findByProjectIdAndSprintIdAndDeletedAtIsNull(UUID projectId, UUID sprintId);

    List<BacklogItem> findByProjectIdAndStatusAndDeletedAtIsNull(UUID projectId, ItemStatus status);

    long countByProjectIdAndStatusAndDeletedAtIsNull(UUID projectId, ItemStatus status);

    long countByProjectIdAndSprintIdAndStatusAndDeletedAtIsNull(UUID projectId, UUID sprintId, ItemStatus status);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE BacklogItem b SET b.assignee = null WHERE b.project.team.id = :teamId AND b.assignee.id = :userId AND b.status <> com.agileorganizer.item.ItemStatus.DONE")
    int unassignActiveItemsForMember(@Param("teamId") UUID teamId, @Param("userId") UUID userId);
}
