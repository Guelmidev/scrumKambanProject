package com.agileorganizer.item;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ChecklistItemRepository extends JpaRepository<ChecklistItem, UUID> {

    List<ChecklistItem> findByItemIdOrderByPositionAsc(UUID itemId);

    long countByItemId(UUID itemId);

    long countByItemIdAndIsCompletedTrue(UUID itemId);
}
