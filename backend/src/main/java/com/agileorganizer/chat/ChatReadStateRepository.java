package com.agileorganizer.chat;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ChatReadStateRepository extends JpaRepository<ChatReadState, UUID> {

    List<ChatReadState> findByTeamIdAndUserId(UUID teamId, UUID userId);

    Optional<ChatReadState> findByTeamIdAndUserIdAndScopeKey(UUID teamId, UUID userId, String scopeKey);
}
