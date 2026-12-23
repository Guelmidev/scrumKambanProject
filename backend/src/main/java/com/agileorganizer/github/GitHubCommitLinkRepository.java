package com.agileorganizer.github;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GitHubCommitLinkRepository extends JpaRepository<GitHubCommitLink, UUID> {

    boolean existsByDeliveryId(String deliveryId);

    List<GitHubCommitLink> findByItemIdOrderByCreatedAtDesc(UUID itemId);

    List<GitHubCommitLink> findByItemIdInOrderByCreatedAtDesc(Collection<UUID> itemIds);

    Optional<GitHubCommitLink> findByIdAndItemId(UUID id, UUID itemId);

    @Query("SELECT g FROM GitHubCommitLink g JOIN FETCH g.item i WHERE i.project.id = :projectId ORDER BY g.createdAt DESC")
    List<GitHubCommitLink> findRecentByProjectId(@Param("projectId") UUID projectId, Pageable pageable);
}
