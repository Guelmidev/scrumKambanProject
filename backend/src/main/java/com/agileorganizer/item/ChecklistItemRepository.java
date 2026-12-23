package com.agileorganizer.item;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface ChecklistItemRepository extends JpaRepository<ChecklistItem, UUID> {

    List<ChecklistItem> findByItemIdOrderByPositionAsc(UUID itemId);

    long countByItemId(UUID itemId);

    long countByItemIdAndIsCompletedTrue(UUID itemId);

    @Query("""
            SELECT c.item.id, COUNT(c), SUM(CASE WHEN c.isCompleted = true THEN 1 ELSE 0 END)
            FROM ChecklistItem c
            WHERE c.item.id IN :itemIds
            GROUP BY c.item.id
            """)
    List<Object[]> countGroupedByItemIds(@Param("itemIds") Collection<UUID> itemIds);
}
