package com.agileorganizer.security;

import com.agileorganizer.exception.BusinessException;
import com.agileorganizer.project.Project;
import com.agileorganizer.project.ProjectRepository;
import com.agileorganizer.team.TeamMember;
import com.agileorganizer.team.TeamMemberRepository;
import com.agileorganizer.team.TeamRepository;
import com.agileorganizer.team.TeamRole;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Map;
import java.util.UUID;

@Component
public class TeamAccessGuard {

    private final TeamRepository teamRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final ProjectRepository projectRepository;

    public TeamAccessGuard(TeamRepository teamRepository,
                           TeamMemberRepository teamMemberRepository,
                           ProjectRepository projectRepository) {
        this.teamRepository = teamRepository;
        this.teamMemberRepository = teamMemberRepository;
        this.projectRepository = projectRepository;
    }

    public TeamMember requireMembership(UUID teamId, UUID userId) {
        if (!teamRepository.existsById(teamId)) {
            throw new BusinessException(
                    HttpStatus.NOT_FOUND,
                    "RESOURCE_NOT_FOUND",
                    "Equipo no encontrado.",
                    "Verifica que el equipo exista o recarga tu lista de equipos.",
                    Map.of("teamId", teamId.toString())
            );
        }
        return teamMemberRepository.findByTeamIdAndUserId(teamId, userId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.FORBIDDEN,
                        "NOT_TEAM_MEMBER",
                        "No perteneces a este equipo.",
                        "Solicita una invitación al OWNER o SM del equipo para acceder a este recurso.",
                        Map.of("teamId", teamId.toString())
                ));
    }

    public TeamMember requireRole(UUID teamId, UUID userId, TeamRole... allowedRoles) {
        TeamMember membership = requireMembership(teamId, userId);
        boolean allowed = Arrays.stream(allowedRoles).anyMatch(r -> r == membership.getRole());
        if (!allowed) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN_ROLE",
                    "Tu rol actual (" + membership.getRole() + ") no tiene permisos para realizar esta acción.",
                    "Contacta con un usuario con rol permitido: " + formatRoles(allowedRoles) + ".",
                    Map.of("currentRole", membership.getRole().name())
            );
        }
        return membership;
    }

    public ProjectContext requireProjectMembership(UUID projectId, UUID userId) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Proyecto no encontrado.",
                        "Verifica que el proyecto exista o recarga la página.",
                        Map.of("projectId", projectId.toString())
                ));
        TeamMember membership = teamMemberRepository.findByTeamIdAndUserId(project.getTeam().getId(), userId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.FORBIDDEN,
                        "NOT_TEAM_MEMBER",
                        "No perteneces al equipo de este proyecto.",
                        "Solicita una invitación al equipo para acceder al proyecto.",
                        Map.of("projectId", projectId.toString(), "teamId", project.getTeam().getId().toString())
                ));
        return new ProjectContext(project, membership);
    }

    public ProjectContext requireProjectRole(UUID projectId, UUID userId, TeamRole... allowedRoles) {
        ProjectContext ctx = requireProjectMembership(projectId, userId);
        boolean allowed = Arrays.stream(allowedRoles).anyMatch(r -> r == ctx.membership().getRole());
        if (!allowed) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN_ROLE",
                    "Tu rol actual (" + ctx.membership().getRole() + ") no tiene permisos para realizar esta acción.",
                    "Contacta con un usuario con rol permitido: " + formatRoles(allowedRoles) + ".",
                    Map.of("currentRole", ctx.membership().getRole().name())
            );
        }
        return ctx;
    }

    private String formatRoles(TeamRole... roles) {
        return String.join(", ", Arrays.stream(roles).map(Enum::name).toList());
    }

    public record ProjectContext(Project project, TeamMember membership) {
    }
}
