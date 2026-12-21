package com.agileorganizer.item;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface TaskCommentRepository extends JpaRepository<TaskComment, UUID> {

    @Query("SELECT c FROM TaskComment c JOIN FETCH c.author WHERE c.item.id = :itemId ORDER BY c.createdAt ASC")
    List<TaskComment> findByItemIdWithAuthorOrderByCreatedAtAsc(@Param("itemId") UUID itemId);
}
