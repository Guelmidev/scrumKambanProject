package com.agileorganizer.audit;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AuditLogRepository extends JpaRepository<AuditLog, UUID> {

    List<AuditLog> findByItemIdOrderByCreatedAtAsc(UUID itemId);

    List<AuditLog> findByProjectIdOrderByCreatedAtDesc(UUID projectId);

    List<AuditLog> findByProjectIdOrderByCreatedAtAsc(UUID projectId);
}
