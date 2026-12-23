package com.agileorganizer.item.dto;

import com.agileorganizer.item.TaskComment;

import java.time.Instant;
import java.util.UUID;

public record CommentResponse(
        UUID id,
        UUID itemId,
        UUID authorId,
        String authorName,
        String authorAvatarUrl,
        String content,
        Instant createdAt,
        Instant updatedAt
) {
    public static CommentResponse from(TaskComment comment) {
        return new CommentResponse(
                comment.getId(),
                comment.getItem().getId(),
                comment.getAuthor().getId(),
                comment.getAuthor().getName(),
                comment.getAuthor().getAvatarUrl(),
                comment.getContent(),
                comment.getCreatedAt(),
                comment.getUpdatedAt()
        );
    }
}
