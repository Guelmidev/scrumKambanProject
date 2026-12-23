package com.agileorganizer.team;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TeamMemberRepository extends JpaRepository<TeamMember, UUID> {

    Optional<TeamMember> findByTeamIdAndUserId(UUID teamId, UUID userId);

    @Query("SELECT tm FROM TeamMember tm JOIN FETCH tm.team WHERE tm.user.id = :userId")
    List<TeamMember> findByUserIdWithTeam(@Param("userId") UUID userId);

    List<TeamMember> findByUserId(UUID userId);

    @Query("SELECT tm FROM TeamMember tm JOIN FETCH tm.user WHERE tm.team.id = :teamId")
    List<TeamMember> findByTeamIdWithUser(@Param("teamId") UUID teamId);

    List<TeamMember> findByTeamId(UUID teamId);

    long countByTeamId(UUID teamId);

    boolean existsByTeamIdAndUserId(UUID teamId, UUID userId);

    @Query("SELECT COUNT(tm) > 0 FROM TeamMember tm WHERE tm.team.id IN :teamIds AND tm.user.avatarUrl = :url")
    boolean existsByTeamIdInAndUserAvatarUrl(@Param("teamIds") java.util.Collection<UUID> teamIds, @Param("url") String url);
}
