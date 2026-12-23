package com.agileorganizer.media;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ItemAttachmentRepository extends JpaRepository<ItemAttachment, UUID> {

    @Query("SELECT a FROM ItemAttachment a JOIN FETCH a.uploadedBy WHERE a.item.id = :itemId ORDER BY a.createdAt DESC")
    List<ItemAttachment> findByItemIdWithUploaderOrderByCreatedAtDesc(@Param("itemId") UUID itemId);

    @Query("SELECT a FROM ItemAttachment a JOIN FETCH a.uploadedBy WHERE a.item.id IN :itemIds ORDER BY a.createdAt DESC")
    List<ItemAttachment> findByItemIdInWithUploaderOrderByCreatedAtDesc(@Param("itemIds") Collection<UUID> itemIds);

    long countByItemId(UUID itemId);

    Optional<ItemAttachment> findByIdAndItemId(UUID id, UUID itemId);

    @Query("SELECT a.storageKey FROM ItemAttachment a WHERE a.item.project.id = :projectId")
    List<String> findStorageKeysByProjectId(@Param("projectId") UUID projectId);

    @Query("SELECT a.storageKey FROM ItemAttachment a WHERE a.item.project.team.id = :teamId")
    List<String> findStorageKeysByTeamId(@Param("teamId") UUID teamId);
}
