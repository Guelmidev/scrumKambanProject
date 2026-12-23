package com.agileorganizer.audit;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface AuditLogRepository extends JpaRepository<AuditLog, UUID> {

    List<AuditLog> findByItemIdOrderByCreatedAtAsc(UUID itemId);

    List<AuditLog> findByProjectIdOrderByCreatedAtDesc(UUID projectId);

    List<AuditLog> findByProjectIdOrderByCreatedAtAsc(UUID projectId);

    @Query("""
            SELECT a FROM AuditLog a
            LEFT JOIN FETCH a.actor
            LEFT JOIN FETCH a.item
            WHERE a.project.id = :projectId
            ORDER BY a.createdAt DESC
            """)
    List<AuditLog> findRecentByProjectId(@Param("projectId") UUID projectId, Pageable pageable);

    @Query("""
            SELECT a FROM AuditLog a
            LEFT JOIN FETCH a.actor
            LEFT JOIN FETCH a.item
            WHERE a.item.id = :itemId
            ORDER BY a.createdAt DESC
            """)
    List<AuditLog> findRecentByItemId(@Param("itemId") UUID itemId, Pageable pageable);
}
