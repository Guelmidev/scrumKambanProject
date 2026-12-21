package com.agileorganizer.team;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TeamInvitationRepository extends JpaRepository<TeamInvitation, UUID> {

    Optional<TeamInvitation> findByCodeIgnoreCase(String code);

    List<TeamInvitation> findByTeamIdAndStatus(UUID teamId, InvitationStatus status);

    List<TeamInvitation> findByTargetEmailIgnoreCaseAndTypeAndStatus(String targetEmail, InvitationType type, InvitationStatus status);

    Optional<TeamInvitation> findFirstByTeamIdAndTypeAndStatus(UUID teamId, InvitationType type, InvitationStatus status);

    boolean existsByCodeIgnoreCase(String code);
}
