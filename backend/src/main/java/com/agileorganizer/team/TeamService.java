package com.agileorganizer.team;

import com.agileorganizer.exception.BusinessException;
import com.agileorganizer.item.BacklogItemRepository;
import com.agileorganizer.media.ItemAttachmentRepository;
import com.agileorganizer.media.StorageService;
import com.agileorganizer.notification.NotificationService;
import com.agileorganizer.notification.NotificationType;
import com.agileorganizer.project.Project;
import com.agileorganizer.project.ProjectRepository;
import com.agileorganizer.project.dto.ProjectSummaryResponse;
import com.agileorganizer.realtime.RealtimeHub;
import com.agileorganizer.security.TeamAccessGuard;
import com.agileorganizer.team.dto.*;
import com.agileorganizer.user.User;
import com.agileorganizer.user.UserRepository;
import com.agileorganizer.user.UserService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.security.SecureRandom;
import java.text.Normalizer;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class TeamService {

    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final TeamRepository teamRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final TeamInvitationRepository teamInvitationRepository;
    private final ProjectRepository projectRepository;
    private final BacklogItemRepository backlogItemRepository;
    private final UserService userService;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final TeamAccessGuard teamAccessGuard;
    private final ItemAttachmentRepository attachmentRepository;
    private final StorageService storageService;
    private final RealtimeHub realtimeHub;

    public TeamService(TeamRepository teamRepository,
                       TeamMemberRepository teamMemberRepository,
                       TeamInvitationRepository teamInvitationRepository,
                       ProjectRepository projectRepository,
                       BacklogItemRepository backlogItemRepository,
                       UserService userService,
                       UserRepository userRepository,
                       NotificationService notificationService,
                       TeamAccessGuard teamAccessGuard,
                       ItemAttachmentRepository attachmentRepository,
                       StorageService storageService,
                       RealtimeHub realtimeHub) {
        this.teamRepository = teamRepository;
        this.teamMemberRepository = teamMemberRepository;
        this.teamInvitationRepository = teamInvitationRepository;
        this.projectRepository = projectRepository;
        this.backlogItemRepository = backlogItemRepository;
        this.userService = userService;
        this.userRepository = userRepository;
        this.notificationService = notificationService;
        this.teamAccessGuard = teamAccessGuard;
        this.attachmentRepository = attachmentRepository;
        this.storageService = storageService;
        this.realtimeHub = realtimeHub;
    }

    @Transactional
    public TeamResponse createTeam(UUID userId, CreateTeamRequest request) {
        User creator = userService.findByIdOrThrow(userId);
        Team team = new Team();
        team.setName(request.name().trim());
        team.setSlug(generateUniqueSlug(request.name()));
        team = teamRepository.save(team);

        TeamMember owner = new TeamMember();
        owner.setTeam(team);
        owner.setUser(creator);
        owner.setRole(TeamRole.OWNER);
        owner.setJoinedAt(Instant.now());
        owner = teamMemberRepository.save(owner);

        return new TeamResponse(
                team.getId(),
                team.getName(),
                team.getSlug(),
                TeamRole.OWNER,
                team.getCreatedAt(),
                List.of(),
                List.of(TeamMemberResponse.from(owner)),
                List.of()
        );
    }

    @Transactional(readOnly = true)
    public List<TeamResponse> listUserTeams(UUID userId) {
        List<TeamMember> memberships = teamMemberRepository.findByUserIdWithTeam(userId);
        if (memberships.isEmpty()) {
            return List.of();
        }

        List<UUID> teamIds = memberships.stream().map(m -> m.getTeam().getId()).toList();
        Map<UUID, List<ProjectSummaryResponse>> projectsByTeam = projectRepository.findByTeamIdIn(teamIds)
                .stream()
                .collect(Collectors.groupingBy(
                        p -> p.getTeam().getId(),
                        Collectors.mapping(ProjectSummaryResponse::from, Collectors.toList())
                ));

        List<TeamResponse> result = new ArrayList<>();
        for (TeamMember membership : memberships) {
            Team team = membership.getTeam();
            List<TeamMemberResponse> members = teamMemberRepository.findByTeamIdWithUser(team.getId())
                    .stream()
                    .map(TeamMemberResponse::from)
                    .toList();

            List<InvitationResponse> invitations = (membership.getRole() == TeamRole.OWNER || membership.getRole() == TeamRole.SM)
                    ? teamInvitationRepository.findByTeamIdAndStatus(team.getId(), InvitationStatus.ACTIVE)
                    .stream()
                    .map(InvitationResponse::from)
                    .toList()
                    : List.of();

            result.add(new TeamResponse(
                    team.getId(),
                    team.getName(),
                    team.getSlug(),
                    membership.getRole(),
                    team.getCreatedAt(),
                    projectsByTeam.getOrDefault(team.getId(), List.of()),
                    members,
                    invitations
            ));
        }
        return result;
    }

    @Transactional
    public void deleteTeam(UUID teamId, UUID userId) {
        teamAccessGuard.requireRole(teamId, userId, TeamRole.OWNER);
        List<Project> projects = projectRepository.findByTeamId(teamId);
        List<UUID> projectIds = projects.stream().map(Project::getId).toList();
        List<String> brandingKeys = new ArrayList<>();
        for (Project p : projects) {
            String logoKey = storageService.extractKeyFromUrl(p.getLogoUrl());
            String bannerKey = storageService.extractKeyFromUrl(p.getBannerUrl());
            if (logoKey != null) brandingKeys.add(logoKey);
            if (bannerKey != null) brandingKeys.add(bannerKey);
        }
        List<String> attachmentKeys = attachmentRepository.findStorageKeysByTeamId(teamId);

        teamRepository.deleteById(teamId);
        teamRepository.flush();

        Runnable cleanup = () -> {
            realtimeHub.disconnectTeam(teamId, projectIds);
            for (String key : brandingKeys) {
                storageService.deleteBrandingQuietly(key);
            }
            for (String key : attachmentKeys) {
                storageService.deleteQuietly(key);
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    cleanup.run();
                }
            });
        } else {
            cleanup.run();
        }
    }

    @Transactional
    public InvitationResponse createInvitation(UUID teamId, UUID userId, CreateInvitationRequest request) {
        TeamMember actorMembership = teamAccessGuard.requireRole(teamId, userId, TeamRole.OWNER, TeamRole.SM);
        if (request.role() == TeamRole.OWNER) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "No se puede crear una invitación con rol OWNER.",
                    "Invita al miembro como PO, SM o DEV y transfiere la propiedad después si es necesario."
            );
        }

        TeamInvitation invitation = new TeamInvitation();
        invitation.setTeam(actorMembership.getTeam());
        invitation.setType(request.type());
        invitation.setRole(request.role());
        invitation.setExpiresAt(request.expiresAt());
        invitation.setMaxUses(request.maxUses());
        invitation.setUsedCount(0);
        invitation.setStatus(InvitationStatus.ACTIVE);
        invitation.setCreatedBy(actorMembership.getUser());

        if (request.type() == InvitationType.CODE) {
            invitation.setCode(generateUniqueCode(actorMembership.getTeam().getName()));
        } else {
            if (request.targetEmail() == null || request.targetEmail().isBlank()) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "VALIDATION_ERROR",
                        "targetEmail es obligatorio para invitaciones de tipo EMAIL.",
                        "Indica el correo electrónico del usuario que deseas invitar."
                );
            }
            invitation.setTargetEmail(request.targetEmail().trim().toLowerCase(Locale.ROOT));
        }

        TeamInvitation saved = teamInvitationRepository.save(invitation);
        if (saved.getType() == InvitationType.EMAIL && saved.getTargetEmail() != null) {
            userRepository.findByEmailIgnoreCase(saved.getTargetEmail()).ifPresent(recipient ->
                    notificationService.notify(
                            recipient,
                            null,
                            NotificationType.INVITATION,
                            "Has sido invitado al equipo " + actorMembership.getTeam().getName() + " como " + saved.getRole() + ".",
                            "/team?invitationId=" + saved.getId()
                    )
            );
        }
        return InvitationResponse.from(saved);
    }

    @Transactional
    public String ensureActiveCodeInvitation(Team team, User creator) {
        return teamInvitationRepository
                .findFirstByTeamIdAndTypeAndStatus(team.getId(), InvitationType.CODE, InvitationStatus.ACTIVE)
                .map(TeamInvitation::getCode)
                .orElseGet(() -> {
                    TeamInvitation invitation = new TeamInvitation();
                    invitation.setTeam(team);
                    invitation.setType(InvitationType.CODE);
                    invitation.setCode(generateUniqueCode(team.getName()));
                    invitation.setRole(TeamRole.DEV);
                    invitation.setUsedCount(0);
                    invitation.setStatus(InvitationStatus.ACTIVE);
                    invitation.setCreatedBy(creator);
                    return teamInvitationRepository.save(invitation).getCode();
                });
    }

    @Transactional
    public void revokeInvitation(UUID teamId, UUID invitationId, UUID userId) {
        teamAccessGuard.requireRole(teamId, userId, TeamRole.OWNER, TeamRole.SM);
        TeamInvitation invitation = teamInvitationRepository.findById(invitationId)
                .filter(i -> i.getTeam().getId().equals(teamId))
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Invitación no encontrada.",
                        "Verifica el identificador de la invitación."
                ));
        invitation.setStatus(InvitationStatus.REVOKED);
        teamInvitationRepository.save(invitation);
    }

    @Transactional
    public TeamMemberResponse acceptInvitation(UUID userId, AcceptInvitationRequest request) {
        User user = userService.findByIdOrThrow(userId);
        TeamInvitation invitation;

        if (request.code() != null && !request.code().isBlank()) {
            invitation = teamInvitationRepository.findByCodeIgnoreCaseForUpdate(request.code().trim())
                    .orElseThrow(() -> invalidInvitation("El código de invitación no existe."));
        } else if (request.invitationId() != null) {
            invitation = teamInvitationRepository.findByIdForUpdate(request.invitationId())
                    .orElseThrow(() -> invalidInvitation("La invitación indicada no existe."));
        } else {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Debes proporcionar code o invitationId.",
                    "Introduce un código de invitación válido o selecciona una invitación pendiente."
            );
        }

        if (invitation.getStatus() != InvitationStatus.ACTIVE) {
            throw invalidInvitation("La invitación ya no está activa (" + invitation.getStatus() + ").");
        }
        if (invitation.getExpiresAt() != null && invitation.getExpiresAt().isBefore(Instant.now())) {
            invitation.setStatus(InvitationStatus.EXPIRED);
            teamInvitationRepository.save(invitation);
            throw invalidInvitation("La invitación ha expirado.");
        }
        if (invitation.getMaxUses() != null && invitation.getUsedCount() >= invitation.getMaxUses()) {
            invitation.setStatus(InvitationStatus.EXPIRED);
            teamInvitationRepository.save(invitation);
            throw invalidInvitation("La invitación ha alcanzado el límite máximo de usos.");
        }
        if (invitation.getType() == InvitationType.EMAIL
                && invitation.getTargetEmail() != null
                && !invitation.getTargetEmail().equalsIgnoreCase(user.getEmail())) {
            throw invalidInvitation("Esta invitación está destinada a otro correo electrónico.");
        }

        Optional<TeamMember> existingMember = teamMemberRepository.findByTeamIdAndUserId(invitation.getTeam().getId(), userId);
        if (existingMember.isPresent()) {
            return TeamMemberResponse.from(existingMember.get());
        }

        TeamMember member = new TeamMember();
        member.setTeam(invitation.getTeam());
        member.setUser(user);
        member.setRole(invitation.getRole());
        member.setJoinedAt(Instant.now());
        member = teamMemberRepository.save(member);

        invitation.setUsedCount(invitation.getUsedCount() + 1);
        if (invitation.getType() == InvitationType.EMAIL
                || (invitation.getMaxUses() != null && invitation.getUsedCount() >= invitation.getMaxUses())) {
            invitation.setStatus(InvitationStatus.ACCEPTED);
        }
        teamInvitationRepository.save(invitation);

        return TeamMemberResponse.from(member);
    }

    @Transactional
    public TeamMemberResponse updateMemberRole(UUID teamId, UUID targetUserId, UUID actorUserId, UpdateMemberRoleRequest request) {
        TeamMember actor = teamAccessGuard.requireRole(teamId, actorUserId, TeamRole.OWNER, TeamRole.SM);
        TeamMember target = teamMemberRepository.findByTeamIdAndUserId(teamId, targetUserId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Miembro no encontrado en el equipo.",
                        "Verifica que el usuario siga perteneciendo al equipo."
                ));

        TeamRole newRole = request.role();

        if (newRole == TeamRole.OWNER) {
            if (actor.getRole() != TeamRole.OWNER) {
                throw new BusinessException(
                        HttpStatus.FORBIDDEN,
                        "FORBIDDEN_ROLE",
                        "Solo el OWNER actual puede transferir la propiedad del equipo.",
                        "Pide al OWNER actual que realice la transferencia."
                );
            }
            if (!actorUserId.equals(targetUserId)) {
                actor.setRole(TeamRole.SM);
                teamMemberRepository.save(actor);
            }
            target.setRole(TeamRole.OWNER);
            return TeamMemberResponse.from(teamMemberRepository.save(target));
        }

        if (target.getRole() == TeamRole.OWNER) {
            if (actor.getRole() != TeamRole.OWNER) {
                throw new BusinessException(
                        HttpStatus.FORBIDDEN,
                        "FORBIDDEN_ROLE",
                        "Un SM no puede modificar el rol del OWNER.",
                        "Solicita al OWNER que transfiera la propiedad si corresponde."
                );
            }
            long memberCount = teamMemberRepository.countByTeamId(teamId);
            if (memberCount > 1) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "OWNER_TRANSFER_REQUIRED",
                        "No puedes dejar al equipo sin un OWNER mientras haya otros miembros.",
                        "Transfiere primero el rol OWNER a otro miembro del equipo."
                );
            }
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "OWNER_TRANSFER_REQUIRED",
                    "El único miembro del equipo debe conservar el rol OWNER.",
                    "Elimina el equipo si deseas darlo de baja."
            );
        }

        target.setRole(newRole);
        return TeamMemberResponse.from(teamMemberRepository.save(target));
    }

    @Transactional
    public void removeMember(UUID teamId, UUID targetUserId, UUID actorUserId) {
        TeamMember actor = teamAccessGuard.requireMembership(teamId, actorUserId);
        boolean isSelf = actorUserId.equals(targetUserId);

        if (!isSelf && actor.getRole() != TeamRole.OWNER && actor.getRole() != TeamRole.SM) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN_ROLE",
                    "Tu rol actual (" + actor.getRole() + ") no permite expulsar miembros.",
                    "Solo el OWNER o un SM pueden expulsar a otros miembros del equipo."
            );
        }

        TeamMember target = teamMemberRepository.findByTeamIdAndUserId(teamId, targetUserId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Miembro no encontrado en el equipo.",
                        "Verifica que el usuario siga perteneciendo al equipo."
                ));

        if (!isSelf && target.getRole() == TeamRole.OWNER) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN_ROLE",
                    "No se puede expulsar al OWNER del equipo.",
                    "El OWNER debe transferir primero la propiedad del equipo."
            );
        }

        if (target.getRole() == TeamRole.OWNER && teamMemberRepository.countByTeamId(teamId) > 1) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "OWNER_TRANSFER_REQUIRED",
                    "El OWNER no puede abandonar el equipo mientras haya otros miembros.",
                    "Transfiere primero el rol OWNER a otro miembro antes de salir."
            );
        }

        // Preserve AuditLog and TaskComment; unassign active (status != DONE) items
        List<UUID> projectIds = projectRepository.findByTeamId(teamId).stream().map(Project::getId).toList();
        backlogItemRepository.unassignActiveItemsForMember(teamId, targetUserId);
        teamMemberRepository.delete(target);
        teamMemberRepository.flush();

        Runnable disconnect = () -> realtimeHub.disconnectUserFromTeam(targetUserId, teamId, projectIds);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    disconnect.run();
                }
            });
        } else {
            disconnect.run();
        }
    }

    private BusinessException invalidInvitation(String message) {
        return new BusinessException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "INVITATION_INVALID",
                message,
                "Solicita un nuevo código o invitación al OWNER o SM del equipo."
        );
    }

    private String generateUniqueSlug(String name) {
        String normalized = Normalizer.normalize(name, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-|-$", "");
        if (normalized.isEmpty()) {
            normalized = "team";
        }
        if (normalized.length() > 120) {
            normalized = normalized.substring(0, 120);
        }
        String candidate = normalized;
        int attempt = 0;
        while (teamRepository.existsBySlug(candidate)) {
            attempt++;
            candidate = normalized + "-" + randomChars(4).toLowerCase(Locale.ROOT) + (attempt > 5 ? attempt : "");
        }
        return candidate;
    }

    private String generateUniqueCode(String teamName) {
        String prefix = Normalizer.normalize(teamName, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toUpperCase(Locale.ROOT)
                .replaceAll("[^A-Z0-9]", "");
        if (prefix.length() > 3) {
            prefix = prefix.substring(0, 3);
        } else if (prefix.isEmpty()) {
            prefix = "AO";
        }
        String code;
        do {
            code = prefix + "-" + randomChars(4);
        } while (teamInvitationRepository.existsByCodeIgnoreCase(code));
        return code;
    }

    private String randomChars(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
        }
        return sb.toString();
    }
}
