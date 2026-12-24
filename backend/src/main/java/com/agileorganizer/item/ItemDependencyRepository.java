package com.agileorganizer.item;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface ItemDependencyRepository extends JpaRepository<ItemDependency, UUID> {

    @Query("""
            SELECT d FROM ItemDependency d
            JOIN FETCH d.dependsOn
            WHERE d.item.id = :itemId
            ORDER BY d.createdAt ASC
            """)
    List<ItemDependency> findByItemIdWithDependsOn(@Param("itemId") UUID itemId);

    @Query("""
            SELECT d FROM ItemDependency d
            JOIN FETCH d.item i
            LEFT JOIN FETCH i.assignee
            WHERE d.dependsOn.id = :dependsOnId
            ORDER BY d.createdAt ASC
            """)
    List<ItemDependency> findByDependsOnIdWithItem(@Param("dependsOnId") UUID dependsOnId);

    @Query("""
            SELECT d FROM ItemDependency d
            JOIN FETCH d.dependsOn
            WHERE d.item.id IN :itemIds
            """)
    List<ItemDependency> findByItemIdInWithDependsOn(@Param("itemIds") Collection<UUID> itemIds);

    @Query("""
            SELECT d FROM ItemDependency d
            WHERE d.item.project.id = :projectId
            """)
    List<ItemDependency> findAllByProjectId(@Param("projectId") UUID projectId);

    @Query("""
            SELECT d FROM ItemDependency d
            JOIN FETCH d.item i
            JOIN FETCH d.dependsOn b
            WHERE b.id IN :blockerIds
              AND i.deletedAt IS NULL
              AND i.status <> com.agileorganizer.item.ItemStatus.DONE
            """)
    List<ItemDependency> findActiveDependentsByBlockerIds(@Param("blockerIds") Collection<UUID> blockerIds);

    boolean existsByItemIdAndDependsOnId(UUID itemId, UUID dependsOnId);

    void deleteByItemIdAndDependsOnId(UUID itemId, UUID dependsOnId);
}
