package com.agileorganizer.chat;

import com.agileorganizer.chat.dto.ChatChannelResponse;
import com.agileorganizer.chat.dto.ChatMessageResponse;
import com.agileorganizer.chat.dto.ChatTypingRequest;
import com.agileorganizer.chat.dto.ChatUnreadSummaryResponse;
import com.agileorganizer.chat.dto.CreateChatChannelRequest;
import com.agileorganizer.chat.dto.MarkChatReadRequest;
import com.agileorganizer.chat.dto.SendChatMessageRequest;
import com.agileorganizer.exception.BusinessException;
import com.agileorganizer.notification.NotificationService;
import com.agileorganizer.notification.NotificationType;
import com.agileorganizer.project.Project;
import com.agileorganizer.project.ProjectRepository;
import com.agileorganizer.realtime.RealtimeHub;
import com.agileorganizer.security.TeamAccessGuard;
import com.agileorganizer.team.TeamMember;
import com.agileorganizer.team.TeamMemberRepository;
import com.agileorganizer.team.TeamRole;
import com.agileorganizer.user.User;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.time.Instant;
import java.util.*;

@Service
public class ChatService {

    private final ChatMessageRepository chatMessageRepository;
    private final ChatChannelRepository chatChannelRepository;
    private final ChatReadStateRepository chatReadStateRepository;
    private final ProjectRepository projectRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final TeamAccessGuard teamAccessGuard;
    private final NotificationService notificationService;
    private final RealtimeHub realtimeHub;

    public ChatService(ChatMessageRepository chatMessageRepository,
                       ChatChannelRepository chatChannelRepository,
                       ChatReadStateRepository chatReadStateRepository,
                       ProjectRepository projectRepository,
                       TeamMemberRepository teamMemberRepository,
                       TeamAccessGuard teamAccessGuard,
                       NotificationService notificationService,
                       RealtimeHub realtimeHub) {
        this.chatMessageRepository = chatMessageRepository;
        this.chatChannelRepository = chatChannelRepository;
        this.chatReadStateRepository = chatReadStateRepository;
        this.projectRepository = projectRepository;
        this.teamMemberRepository = teamMemberRepository;
        this.teamAccessGuard = teamAccessGuard;
        this.notificationService = notificationService;
        this.realtimeHub = realtimeHub;
    }

    @Transactional(readOnly = true)
    public List<ChatChannelResponse> listChannels(UUID teamId, UUID userId) {
        TeamMember membership = teamAccessGuard.requireMembership(teamId, userId);
        boolean isManager = membership.getRole() == TeamRole.OWNER || membership.getRole() == TeamRole.SM;

        return chatChannelRepository.findByTeamIdOrderByNameAsc(teamId)
                .stream()
                .filter(ch -> !Boolean.TRUE.equals(ch.getIsPrivate())
                        || isManager
                        || (ch.getMemberIds() != null && ch.getMemberIds().contains(userId)))
                .map(ChatChannelResponse::from)
                .toList();
    }

    @Transactional
    public ChatChannelResponse createChannel(UUID teamId, UUID userId, CreateChatChannelRequest request) {
        TeamMember membership = teamAccessGuard.requireRole(teamId, userId, TeamRole.OWNER, TeamRole.PO, TeamRole.SM);
        String slug = normalizeChannelName(request.name());
        if (slug.isEmpty() || "general".equals(slug)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Nombre de canal inválido o reservado ('general').",
                    "Elige otro nombre como 'diseño', 'qa' o 'soporte'."
            );
        }
        if (chatChannelRepository.existsByTeamIdAndNameIgnoreCase(teamId, slug)) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "CHANNEL_ALREADY_EXISTS",
                    "Ya existe un canal llamado '#" + slug + "' en este equipo.",
                    "Elige otro nombre para el canal."
            );
        }

        boolean isPrivate = Boolean.TRUE.equals(request.isPrivate());
        Set<UUID> validMemberIds = new HashSet<>();
        if (isPrivate) {
            Set<UUID> teamUserIds = new HashSet<>();
            for (TeamMember tm : teamMemberRepository.findByTeamIdWithUser(teamId)) {
                teamUserIds.add(tm.getUser().getId());
            }
            validMemberIds.add(userId);
            if (request.memberIds() != null) {
                for (UUID mId : request.memberIds()) {
                    if (teamUserIds.contains(mId)) {
                        validMemberIds.add(mId);
                    }
                }
            }
        }

        ChatChannel channel = new ChatChannel();
        channel.setTeam(membership.getTeam());
        channel.setName(slug);
        channel.setDescription(request.description() != null && !request.description().isBlank()
                ? request.description().trim()
                : null);
        channel.setIsPrivate(isPrivate);
        channel.setCreatedBy(membership.getUser());
        channel.setMemberIds(validMemberIds);
        channel.setCreatedAt(Instant.now());
        channel = chatChannelRepository.saveAndFlush(channel);

        ChatChannelResponse dto = ChatChannelResponse.from(channel);
        if (Boolean.TRUE.equals(channel.getIsPrivate())) {
            realtimeHub.publishToUsers(
                    resolvePrivateChannelRecipients(teamId, channel),
                    "chat:channels_changed",
                    Map.of("channelId", channel.getId().toString())
            );
        } else {
            realtimeHub.publishToTeam(teamId, "chat:channels_changed", Map.of("channelId", channel.getId().toString()));
        }
        return dto;
    }

    @Transactional
    public void deleteChannel(UUID channelId, UUID userId) {
        ChatChannel channel = chatChannelRepository.findById(channelId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Canal no encontrado.",
                        "Recarga el chat."
                ));
        UUID teamId = channel.getTeam().getId();
        teamAccessGuard.requireRole(teamId, userId, TeamRole.OWNER, TeamRole.PO, TeamRole.SM);
        boolean wasPrivate = Boolean.TRUE.equals(channel.getIsPrivate());
        Set<UUID> recipients = wasPrivate ? resolvePrivateChannelRecipients(teamId, channel) : Set.of();
        chatChannelRepository.delete(channel);
        if (wasPrivate) {
            realtimeHub.publishToUsers(recipients, "chat:channels_changed", Map.of("channelId", channelId.toString(), "deleted", true));
        } else {
            realtimeHub.publishToTeam(teamId, "chat:channels_changed", Map.of("channelId", channelId.toString(), "deleted", true));
        }
    }

    @Transactional(readOnly = true)
    public List<ChatMessageResponse> listMessages(UUID teamId,
                                                  UUID userId,
                                                  ChatChannelType channel,
                                                  UUID peerId,
                                                  UUID projectId,
                                                  UUID channelId,
                                                  int limit) {
        TeamMember membership = teamAccessGuard.requireMembership(teamId, userId);
        int safeLimit = Math.max(1, Math.min(limit, 100));
        PageRequest page = PageRequest.of(0, safeLimit);

        List<ChatMessage> raw = switch (channel) {
            case DM -> {
                if (peerId == null) {
                    throw new BusinessException(
                            HttpStatus.BAD_REQUEST,
                            "VALIDATION_ERROR",
                            "Debes indicar el miembro (peerId) para leer mensajes privados.",
                            "Selecciona un compañero en la barra lateral del chat."
                    );
                }
                yield chatMessageRepository.findDirectMessages(teamId, userId, peerId, page);
            }
            case PROJECT -> {
                if (projectId == null) {
                    throw new BusinessException(
                            HttpStatus.BAD_REQUEST,
                            "VALIDATION_ERROR",
                            "Debes indicar el proyecto (projectId).",
                            "Selecciona un proyecto en la barra lateral del chat."
                    );
                }
                requireProjectInTeam(teamId, projectId);
                yield chatMessageRepository.findProjectMessages(teamId, projectId, page);
            }
            case CHANNEL -> {
                if (channelId == null) {
                    throw new BusinessException(
                            HttpStatus.BAD_REQUEST,
                            "VALIDATION_ERROR",
                            "Debes indicar el canal (channelId).",
                            "Selecciona un canal en la barra lateral del chat."
                    );
                }
                ChatChannel ch = requireChannelAccess(teamId, channelId, membership);
                yield chatMessageRepository.findCustomChannelMessages(teamId, ch.getId(), page);
            }
            case TEAM -> chatMessageRepository.findTeamChannelMessages(teamId, page);
        };

        List<ChatMessage> ordered = new ArrayList<>(raw);
        Collections.reverse(ordered);
        return ordered.stream().map(ChatMessageResponse::from).toList();
    }

    @Transactional
    public ChatMessageResponse sendMessage(UUID teamId, UUID userId, SendChatMessageRequest request) {
        TeamMember membership = teamAccessGuard.requireMembership(teamId, userId);
        User sender = membership.getUser();
        List<TeamMember> teamMembers = teamMemberRepository.findByTeamIdWithUser(teamId);

        ChatMessage message = new ChatMessage();
        message.setTeam(membership.getTeam());
        message.setChannelType(request.channelType());
        message.setSender(sender);
        message.setContent(request.content().trim());
        message.setCreatedAt(Instant.now());

        ChatChannel customChannel = null;
        Project targetProject = null;

        switch (request.channelType()) {
            case DM -> {
                if (request.recipientId() == null) {
                    throw new BusinessException(
                            HttpStatus.BAD_REQUEST,
                            "VALIDATION_ERROR",
                            "Debes indicar un destinatario para un mensaje privado.",
                            "Selecciona un miembro del equipo."
                    );
                }
                User recipient = teamMembers.stream()
                        .map(TeamMember::getUser)
                        .filter(u -> u.getId().equals(request.recipientId()))
                        .findFirst()
                        .orElseThrow(() -> new BusinessException(
                                HttpStatus.BAD_REQUEST,
                                "VALIDATION_ERROR",
                                "El destinatario no pertenece a este equipo.",
                                "Selecciona un miembro activo del equipo."
                        ));
                message.setRecipient(recipient);
            }
            case PROJECT -> {
                if (request.projectId() == null) {
                    throw new BusinessException(
                            HttpStatus.BAD_REQUEST,
                            "VALIDATION_ERROR",
                            "Debes indicar un proyecto.",
                            "Selecciona un proyecto."
                    );
                }
                targetProject = requireProjectInTeam(teamId, request.projectId());
                message.setProjectId(targetProject.getId());
            }
            case CHANNEL -> {
                if (request.channelId() == null) {
                    throw new BusinessException(
                            HttpStatus.BAD_REQUEST,
                            "VALIDATION_ERROR",
                            "Debes indicar un canal.",
                            "Selecciona un canal."
                    );
                }
                customChannel = requireChannelAccess(teamId, request.channelId(), membership);
                message.setChannelId(customChannel.getId());
            }
            case TEAM -> {
                // default #general
            }
        }

        message = chatMessageRepository.saveAndFlush(message);
        String sentScopeKey = resolveScopeKey(
                message.getChannelType(),
                message.getRecipient() != null ? message.getRecipient().getId() : null,
                message.getProjectId(),
                message.getChannelId()
        );
        upsertReadState(membership, sentScopeKey, message.getCreatedAt());
        if (sentScopeKey != null) {
            realtimeHub.publishToUser(userId, "chat:read", Map.of(
                    "teamId", teamId.toString(),
                    "scopeKey", sentScopeKey
            ));
        }
        ChatMessageResponse dto = ChatMessageResponse.from(message);

        if (message.getChannelType() == ChatChannelType.DM && message.getRecipient() != null) {
            realtimeHub.publishToUsers(
                    List.of(sender.getId(), message.getRecipient().getId()),
                    "chat:message",
                    dto
            );
            if (!message.getRecipient().getId().equals(sender.getId())) {
                notificationService.notify(
                        message.getRecipient(),
                        null,
                        NotificationType.DIRECT_MESSAGE,
                        "Nuevo mensaje privado de " + sender.getName() + ".",
                        "/chat?peer=" + sender.getId()
                );
            }
        } else if (message.getChannelType() == ChatChannelType.CHANNEL && customChannel != null && Boolean.TRUE.equals(customChannel.getIsPrivate())) {
            Set<UUID> recipients = resolvePrivateChannelRecipients(teamId, customChannel);
            realtimeHub.publishToUsers(recipients, "chat:message", dto);
            List<TeamMember> channelMembers = teamMembers.stream()
                    .filter(tm -> recipients.contains(tm.getUser().getId()))
                    .toList();
            notifyMentions(sender, message.getContent(), channelMembers, null, "/chat?channelId=" + customChannel.getId(), "#" + customChannel.getName());
        } else {
            realtimeHub.publishToTeam(teamId, "chat:message", dto);
            String targetUrl = switch (message.getChannelType()) {
                case PROJECT -> "/chat?project=" + targetProject.getId();
                case CHANNEL -> "/chat?channelId=" + customChannel.getId();
                default -> "/chat";
            };
            String place = switch (message.getChannelType()) {
                case PROJECT -> "#" + targetProject.getName();
                case CHANNEL -> "#" + customChannel.getName();
                default -> "#general";
            };
            notifyMentions(sender, message.getContent(), teamMembers, targetProject, targetUrl, place);
        }

        return dto;
    }

    @Transactional(readOnly = true)
    public ChatUnreadSummaryResponse getUnreadCounts(UUID teamId, UUID userId) {
        TeamMember membership = teamAccessGuard.requireMembership(teamId, userId);
        boolean isManager = membership.getRole() == TeamRole.OWNER || membership.getRole() == TeamRole.SM;

        Map<String, Instant> readByScope = new HashMap<>();
        for (ChatReadState state : chatReadStateRepository.findByTeamIdAndUserId(teamId, userId)) {
            readByScope.put(state.getScopeKey(), state.getLastReadAt());
        }

        Map<String, Long> byScope = new LinkedHashMap<>();
        long total = 0;

        long teamUnread = chatMessageRepository.countUnreadTeamMessages(
                teamId, userId, readByScope.getOrDefault("TEAM", Instant.EPOCH));
        if (teamUnread > 0) {
            byScope.put("TEAM", teamUnread);
            total += teamUnread;
        }

        for (Project project : projectRepository.findByTeamId(teamId)) {
            String key = "PROJECT:" + project.getId();
            long count = chatMessageRepository.countUnreadProjectMessages(
                    teamId, project.getId(), userId, readByScope.getOrDefault(key, Instant.EPOCH));
            if (count > 0) {
                byScope.put(key, count);
                total += count;
            }
        }

        for (ChatChannel ch : chatChannelRepository.findByTeamIdOrderByNameAsc(teamId)) {
            boolean visible = !Boolean.TRUE.equals(ch.getIsPrivate())
                    || isManager
                    || (ch.getMemberIds() != null && ch.getMemberIds().contains(userId));
            if (!visible) continue;
            String key = "CHANNEL:" + ch.getId();
            long count = chatMessageRepository.countUnreadCustomChannelMessages(
                    teamId, ch.getId(), userId, readByScope.getOrDefault(key, Instant.EPOCH));
            if (count > 0) {
                byScope.put(key, count);
                total += count;
            }
        }

        for (TeamMember tm : teamMemberRepository.findByTeamIdWithUser(teamId)) {
            UUID peerId = tm.getUser().getId();
            if (peerId.equals(userId)) continue;
            String key = "DM:" + peerId;
            long count = chatMessageRepository.countUnreadDirectMessages(
                    teamId, peerId, userId, readByScope.getOrDefault(key, Instant.EPOCH));
            if (count > 0) {
                byScope.put(key, count);
                total += count;
            }
        }

        return new ChatUnreadSummaryResponse(total, byScope);
    }

    @Transactional
    public void markRead(UUID teamId, UUID userId, MarkChatReadRequest request) {
        TeamMember membership = teamAccessGuard.requireMembership(teamId, userId);
        if (request.channelType() == ChatChannelType.PROJECT && request.projectId() != null) {
            requireProjectInTeam(teamId, request.projectId());
        } else if (request.channelType() == ChatChannelType.CHANNEL && request.channelId() != null) {
            requireChannelAccess(teamId, request.channelId(), membership);
        } else if (request.channelType() == ChatChannelType.DM && request.peerId() != null) {
            if (teamMemberRepository.findByTeamIdAndUserId(teamId, request.peerId()).isEmpty()) {
                throw new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "El miembro indicado no pertenece a este equipo.",
                        "Recarga la lista de miembros del equipo."
                );
            }
        }
        String scopeKey = resolveScopeKey(request.channelType(), request.peerId(), request.projectId(), request.channelId());
        if (scopeKey == null) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Faltan parámetros del canal para marcar como leído.",
                    "Indica peerId, projectId o channelId según el tipo de canal."
            );
        }
        upsertReadState(membership, scopeKey, Instant.now());
        realtimeHub.publishToUser(userId, "chat:read", Map.of(
                "teamId", teamId.toString(),
                "scopeKey", scopeKey
        ));
    }

    @Transactional(readOnly = true)
    public void sendTyping(UUID teamId, UUID userId, ChatTypingRequest request) {
        TeamMember membership = teamAccessGuard.requireMembership(teamId, userId);
        User sender = membership.getUser();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("userId", sender.getId().toString());
        payload.put("userName", sender.getName());
        payload.put("channelType", request.channelType().name());
        if (request.projectId() != null) payload.put("projectId", request.projectId().toString());
        if (request.channelId() != null) payload.put("channelId", request.channelId().toString());
        if (request.recipientId() != null) payload.put("recipientId", request.recipientId().toString());

        switch (request.channelType()) {
            case DM -> {
                if (request.recipientId() == null) return;
                if (teamMemberRepository.findByTeamIdAndUserId(teamId, request.recipientId()).isEmpty()) {
                    return;
                }
                realtimeHub.publishToUsers(List.of(request.recipientId()), "chat:typing", payload);
            }
            case PROJECT -> {
                if (request.projectId() == null) return;
                requireProjectInTeam(teamId, request.projectId());
                realtimeHub.publishToTeam(teamId, "chat:typing", payload);
            }
            case CHANNEL -> {
                if (request.channelId() == null) return;
                ChatChannel ch = requireChannelAccess(teamId, request.channelId(), membership);
                if (Boolean.TRUE.equals(ch.getIsPrivate())) {
                    realtimeHub.publishToUsers(resolvePrivateChannelRecipients(teamId, ch), "chat:typing", payload);
                } else {
                    realtimeHub.publishToTeam(teamId, "chat:typing", payload);
                }
            }
            case TEAM -> realtimeHub.publishToTeam(teamId, "chat:typing", payload);
        }
    }

    private String resolveScopeKey(ChatChannelType type, UUID peerId, UUID projectId, UUID channelId) {
        return switch (type) {
            case TEAM -> "TEAM";
            case PROJECT -> projectId != null ? "PROJECT:" + projectId : null;
            case CHANNEL -> channelId != null ? "CHANNEL:" + channelId : null;
            case DM -> peerId != null ? "DM:" + peerId : null;
        };
    }

    private void upsertReadState(TeamMember membership, String scopeKey, Instant timestamp) {
        if (scopeKey == null) return;
        UUID teamId = membership.getTeam().getId();
        UUID userId = membership.getUser().getId();
        ChatReadState state = chatReadStateRepository.findByTeamIdAndUserIdAndScopeKey(teamId, userId, scopeKey)
                .orElseGet(() -> {
                    ChatReadState fresh = new ChatReadState();
                    fresh.setTeam(membership.getTeam());
                    fresh.setUser(membership.getUser());
                    fresh.setScopeKey(scopeKey);
                    return fresh;
                });
        if (state.getLastReadAt() == null || timestamp.isAfter(state.getLastReadAt())) {
            state.setLastReadAt(timestamp);
            chatReadStateRepository.save(state);
        }
    }

    @Transactional
    public void deleteMessage(UUID messageId, UUID userId) {
        ChatMessage message = chatMessageRepository.findById(messageId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Mensaje no encontrado.",
                        "Recarga el chat."
                ));

        TeamMember membership = teamAccessGuard.requireMembership(message.getTeam().getId(), userId);
        boolean isAuthor = message.getSender().getId().equals(userId);
        boolean isDm = message.getChannelType() == ChatChannelType.DM;
        boolean isMod = !isDm && (membership.getRole() == TeamRole.OWNER || membership.getRole() == TeamRole.SM);
        if (!isAuthor && !isMod) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN_ROLE",
                    "Solo el autor o un OWNER/SM puede eliminar este mensaje.",
                    "No tienes permisos para eliminar mensajes de otros miembros."
            );
        }

        UUID teamId = message.getTeam().getId();
        ChatChannelType channel = message.getChannelType();
        UUID channelId = message.getChannelId();
        UUID senderId = message.getSender().getId();
        UUID recipientId = message.getRecipient() != null ? message.getRecipient().getId() : null;

        chatMessageRepository.delete(message);
        Map<String, Object> evt = Map.of("messageId", messageId.toString(), "deleted", true);
        if (channel == ChatChannelType.DM) {
            List<UUID> targets = recipientId != null ? List.of(senderId, recipientId) : List.of(senderId);
            realtimeHub.publishToUsers(targets, "chat:deleted", evt);
        } else if (channel == ChatChannelType.CHANNEL && channelId != null) {
            chatChannelRepository.findById(channelId).ifPresentOrElse(ch -> {
                if (Boolean.TRUE.equals(ch.getIsPrivate())) {
                    realtimeHub.publishToUsers(resolvePrivateChannelRecipients(teamId, ch), "chat:deleted", evt);
                } else {
                    realtimeHub.publishToTeam(teamId, "chat:deleted", evt);
                }
            }, () -> realtimeHub.publishToTeam(teamId, "chat:deleted", evt));
        } else {
            realtimeHub.publishToTeam(teamId, "chat:deleted", evt);
        }
    }

    private Set<UUID> resolvePrivateChannelRecipients(UUID teamId, ChatChannel channel) {
        Set<UUID> recipients = new HashSet<>();
        if (channel.getMemberIds() != null) {
            recipients.addAll(channel.getMemberIds());
        }
        for (TeamMember tm : teamMemberRepository.findByTeamIdWithUser(teamId)) {
            if (tm.getRole() == TeamRole.OWNER || tm.getRole() == TeamRole.SM) {
                recipients.add(tm.getUser().getId());
            }
        }
        return recipients;
    }

    private Project requireProjectInTeam(UUID teamId, UUID projectId) {
        return projectRepository.findById(projectId)
                .filter(p -> p.getTeam().getId().equals(teamId))
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Proyecto no encontrado en este equipo.",
                        "Selecciona un proyecto válido."
                ));
    }

    private ChatChannel requireChannelAccess(UUID teamId, UUID channelId, TeamMember membership) {
        ChatChannel ch = chatChannelRepository.findById(channelId)
                .filter(c -> c.getTeam().getId().equals(teamId))
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Canal no encontrado en este equipo.",
                        "Recarga la lista de canales."
                ));
        if (Boolean.TRUE.equals(ch.getIsPrivate())) {
            boolean isManager = membership.getRole() == TeamRole.OWNER || membership.getRole() == TeamRole.SM;
            boolean isMember = ch.getMemberIds() != null && ch.getMemberIds().contains(membership.getUser().getId());
            if (!isManager && !isMember) {
                throw new BusinessException(
                        HttpStatus.FORBIDDEN,
                        "FORBIDDEN_CHANNEL",
                        "Este canal es privado y no perteneces a él.",
                        "Pide a un Owner, PO o SM que te añada al canal."
                );
            }
        }
        return ch;
    }

    private void notifyMentions(User sender, String content, List<TeamMember> scope, Project project, String url, String place) {
        List<User> mentioned = MentionParser.resolveMentionedUsers(content, scope, sender.getId());
        for (User u : mentioned) {
            notificationService.notify(
                    u,
                    project,
                    NotificationType.MENTIONED,
                    sender.getName() + " te mencionó en " + place + ".",
                    url
            );
        }
    }

    private String normalizeChannelName(String raw) {
        if (raw == null) return "";
        String nfd = Normalizer.normalize(raw.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return nfd.replaceAll("\\p{M}+", "")
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
    }
}
