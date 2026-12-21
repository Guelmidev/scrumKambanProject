package com.agileorganizer.github;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GitHubCommitLinkRepository extends JpaRepository<GitHubCommitLink, UUID> {

    boolean existsByDeliveryId(String deliveryId);

    List<GitHubCommitLink> findByItemIdOrderByCreatedAtDesc(UUID itemId);

    List<GitHubCommitLink> findByItemIdInOrderByCreatedAtDesc(Collection<UUID> itemIds);

    Optional<GitHubCommitLink> findByIdAndItemId(UUID id, UUID itemId);
}
