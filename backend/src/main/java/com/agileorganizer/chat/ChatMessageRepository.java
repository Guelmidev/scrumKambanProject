package com.agileorganizer.chat;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, UUID> {

    @Query("""
            SELECT COUNT(m) FROM ChatMessage m
            WHERE m.team.id = :teamId
              AND m.channelType = com.agileorganizer.chat.ChatChannelType.TEAM
              AND m.sender.id <> :userId
              AND m.createdAt > :since
            """)
    long countUnreadTeamMessages(@Param("teamId") UUID teamId,
                                 @Param("userId") UUID userId,
                                 @Param("since") Instant since);

    @Query("""
            SELECT COUNT(m) FROM ChatMessage m
            WHERE m.team.id = :teamId
              AND m.channelType = com.agileorganizer.chat.ChatChannelType.PROJECT
              AND m.projectId = :projectId
              AND m.sender.id <> :userId
              AND m.createdAt > :since
            """)
    long countUnreadProjectMessages(@Param("teamId") UUID teamId,
                                    @Param("projectId") UUID projectId,
                                    @Param("userId") UUID userId,
                                    @Param("since") Instant since);

    @Query("""
            SELECT COUNT(m) FROM ChatMessage m
            WHERE m.team.id = :teamId
              AND m.channelType = com.agileorganizer.chat.ChatChannelType.CHANNEL
              AND m.channelId = :channelId
              AND m.sender.id <> :userId
              AND m.createdAt > :since
            """)
    long countUnreadCustomChannelMessages(@Param("teamId") UUID teamId,
                                          @Param("channelId") UUID channelId,
                                          @Param("userId") UUID userId,
                                          @Param("since") Instant since);

    @Query("""
            SELECT COUNT(m) FROM ChatMessage m
            WHERE m.team.id = :teamId
              AND m.channelType = com.agileorganizer.chat.ChatChannelType.DM
              AND m.sender.id = :peerId
              AND m.recipient.id = :userId
              AND m.createdAt > :since
            """)
    long countUnreadDirectMessages(@Param("teamId") UUID teamId,
                                   @Param("peerId") UUID peerId,
                                   @Param("userId") UUID userId,
                                   @Param("since") Instant since);

    @Query("""
            SELECT m FROM ChatMessage m
            JOIN FETCH m.sender
            WHERE m.team.id = :teamId AND m.channelType = com.agileorganizer.chat.ChatChannelType.TEAM
            ORDER BY m.createdAt DESC
            """)
    List<ChatMessage> findTeamChannelMessages(@Param("teamId") UUID teamId, Pageable pageable);

    @Query("""
            SELECT m FROM ChatMessage m
            JOIN FETCH m.sender
            WHERE m.team.id = :teamId
              AND m.channelType = com.agileorganizer.chat.ChatChannelType.PROJECT
              AND m.projectId = :projectId
            ORDER BY m.createdAt DESC
            """)
    List<ChatMessage> findProjectMessages(@Param("teamId") UUID teamId,
                                          @Param("projectId") UUID projectId,
                                          Pageable pageable);

    @Query("""
            SELECT m FROM ChatMessage m
            JOIN FETCH m.sender
            WHERE m.team.id = :teamId
              AND m.channelType = com.agileorganizer.chat.ChatChannelType.CHANNEL
              AND m.channelId = :channelId
            ORDER BY m.createdAt DESC
            """)
    List<ChatMessage> findCustomChannelMessages(@Param("teamId") UUID teamId,
                                                @Param("channelId") UUID channelId,
                                                Pageable pageable);

    @Query("""
            SELECT m FROM ChatMessage m
            JOIN FETCH m.sender
            LEFT JOIN FETCH m.recipient
            WHERE m.team.id = :teamId
              AND m.channelType = com.agileorganizer.chat.ChatChannelType.DM
              AND (
                    (m.sender.id = :userA AND m.recipient.id = :userB)
                 OR (m.sender.id = :userB AND m.recipient.id = :userA)
              )
            ORDER BY m.createdAt DESC
            """)
    List<ChatMessage> findDirectMessages(@Param("teamId") UUID teamId,
                                         @Param("userA") UUID userA,
                                         @Param("userB") UUID userB,
                                         Pageable pageable);
}
