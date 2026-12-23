package com.agileorganizer.project;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProjectRepository extends JpaRepository<Project, UUID> {

    List<Project> findByTeamId(UUID teamId);

    List<Project> findByTeamIdIn(Collection<UUID> teamIds);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Project p WHERE p.id = :id")
    Optional<Project> findByIdForUpdate(@Param("id") UUID id);

    @Query("SELECT COUNT(p) > 0 FROM Project p WHERE p.team.id IN :teamIds AND (p.logoUrl = :url OR p.bannerUrl = :url)")
    boolean existsByTeamIdInAndBrandingUrl(@Param("teamIds") Collection<UUID> teamIds, @Param("url") String url);
}
