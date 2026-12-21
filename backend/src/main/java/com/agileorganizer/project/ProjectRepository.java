package com.agileorganizer.project;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface ProjectRepository extends JpaRepository<Project, UUID> {

    List<Project> findByTeamId(UUID teamId);

    List<Project> findByTeamIdIn(Collection<UUID> teamIds);
}
