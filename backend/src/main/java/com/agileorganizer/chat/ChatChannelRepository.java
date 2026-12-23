package com.agileorganizer.chat;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ChatChannelRepository extends JpaRepository<ChatChannel, UUID> {

    List<ChatChannel> findByTeamIdOrderByNameAsc(UUID teamId);

    boolean existsByTeamIdAndNameIgnoreCase(UUID teamId, String name);
}
