package com.agileorganizer.chat;

import com.agileorganizer.chat.dto.ChatMessageResponse;
import com.agileorganizer.chat.dto.SendChatMessageRequest;
import com.agileorganizer.exception.BusinessException;
import com.agileorganizer.notification.NotificationService;
import com.agileorganizer.notification.NotificationType;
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

import java.time.Instant;
import java.util.*;

@Service
public class ChatService {

    private final ChatMessageRepository chatMessageRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final TeamAccessGuard teamAccessGuard;
    private final NotificationService notificationService;
    private final RealtimeHub realtimeHub;

    public ChatService(ChatMessageRepository chatMessageRepository,
                       TeamMemberRepository teamMemberRepository,
                       TeamAccessGuard teamAccessGuard,
                       NotificationService notificationService,
                       RealtimeHub realtimeHub) {
        this.chatMessageRepository = chatMessageRepository;
        this.teamMemberRepository = teamMemberRepository;
        this.teamAccessGuard = teamAccessGuard;
        this.notificationService = notificationService;
        this.realtimeHub = realtimeHub;
    }

    @Transactional(readOnly = true)
    public List<ChatMessageResponse> listMessages(UUID teamId,
                                                  UUID userId,
                                                  ChatChannelType channel,
                                                  UUID peerId,
                                                  int limit) {
        teamAccessGuard.requireMembership(teamId, userId);
        int safeLimit = Math.max(1, Math.min(limit, 100));
        PageRequest page = PageRequest.of(0, safeLimit);

        List<ChatMessage> raw;
        if (channel == ChatChannelType.DM) {
            if (peerId == null) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "VALIDATION_ERROR",
                        "Debes indicar el miembro (peerId) para leer mensajes privados.",
                        "Selecciona un compañero en la barra lateral del chat."
                );
            }
            raw = chatMessageRepository.findDirectMessages(teamId, userId, peerId, page);
        } else {
            raw = chatMessageRepository.findTeamChannelMessages(teamId, page);
        }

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

        if (request.channelType() == ChatChannelType.DM) {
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

        message = chatMessageRepository.saveAndFlush(message);
        ChatMessageResponse dto = ChatMessageResponse.from(message);

        if (message.getChannelType() == ChatChannelType.TEAM) {
            realtimeHub.publishToTeam(teamId, "chat:message", dto);
            List<User> mentioned = MentionParser.resolveMentionedUsers(message.getContent(), teamMembers, sender.getId());
            for (User u : mentioned) {
                notificationService.notify(
                        u,
                        null,
                        NotificationType.MENTIONED,
                        sender.getName() + " te mencionó en el chat del equipo.",
                        "/chat"
                );
            }
        } else if (message.getRecipient() != null) {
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
        }

        return dto;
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
        boolean isMod = membership.getRole() == TeamRole.OWNER || membership.getRole() == TeamRole.SM;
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
        UUID senderId = message.getSender().getId();
        UUID recipientId = message.getRecipient() != null ? message.getRecipient().getId() : null;

        chatMessageRepository.delete(message);
        Map<String, Object> evt = Map.of("messageId", messageId.toString(), "deleted", true);
        if (channel == ChatChannelType.TEAM) {
            realtimeHub.publishToTeam(teamId, "chat:deleted", evt);
        } else {
            List<UUID> targets = recipientId != null ? List.of(senderId, recipientId) : List.of(senderId);
            realtimeHub.publishToUsers(targets, "chat:deleted", evt);
        }
    }
}
