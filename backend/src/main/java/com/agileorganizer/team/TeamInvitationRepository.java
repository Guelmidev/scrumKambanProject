package com.agileorganizer.team;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TeamInvitationRepository extends JpaRepository<TeamInvitation, UUID> {

    Optional<TeamInvitation> findByCodeIgnoreCase(String code);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM TeamInvitation i WHERE LOWER(i.code) = LOWER(:code)")
    Optional<TeamInvitation> findByCodeIgnoreCaseForUpdate(@Param("code") String code);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM TeamInvitation i WHERE i.id = :id")
    Optional<TeamInvitation> findByIdForUpdate(@Param("id") UUID id);

    List<TeamInvitation> findByTeamIdAndStatus(UUID teamId, InvitationStatus status);

    List<TeamInvitation> findByTargetEmailIgnoreCaseAndTypeAndStatus(String targetEmail, InvitationType type, InvitationStatus status);

    Optional<TeamInvitation> findFirstByTeamIdAndTypeAndStatus(UUID teamId, InvitationType type, InvitationStatus status);

    boolean existsByCodeIgnoreCase(String code);
}
