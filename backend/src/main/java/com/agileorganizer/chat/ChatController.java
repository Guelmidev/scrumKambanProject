package com.agileorganizer.chat;

import com.agileorganizer.chat.dto.ChatChannelResponse;
import com.agileorganizer.chat.dto.ChatMessageResponse;
import com.agileorganizer.chat.dto.ChatTypingRequest;
import com.agileorganizer.chat.dto.ChatUnreadSummaryResponse;
import com.agileorganizer.chat.dto.CreateChatChannelRequest;
import com.agileorganizer.chat.dto.MarkChatReadRequest;
import com.agileorganizer.chat.dto.SendChatMessageRequest;
import com.agileorganizer.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
public class ChatController {

    private final ChatService chatService;

    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    @GetMapping("/api/teams/{teamId}/chat/channels")
    public List<ChatChannelResponse> listChannels(
            @PathVariable UUID teamId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return chatService.listChannels(teamId, principal.id());
    }

    @PostMapping("/api/teams/{teamId}/chat/channels")
    public ResponseEntity<ChatChannelResponse> createChannel(
            @PathVariable UUID teamId,
            @Valid @RequestBody CreateChatChannelRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(chatService.createChannel(teamId, principal.id(), request));
    }

    @DeleteMapping("/api/chat/channels/{channelId}")
    public ResponseEntity<Void> deleteChannel(
            @PathVariable UUID channelId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        chatService.deleteChannel(channelId, principal.id());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/teams/{teamId}/chat/messages")
    public List<ChatMessageResponse> listMessages(
            @PathVariable UUID teamId,
            @RequestParam(defaultValue = "TEAM") ChatChannelType channel,
            @RequestParam(required = false) UUID peerId,
            @RequestParam(required = false) UUID projectId,
            @RequestParam(required = false) UUID channelId,
            @RequestParam(defaultValue = "50") int limit,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return chatService.listMessages(teamId, principal.id(), channel, peerId, projectId, channelId, limit);
    }

    @PostMapping("/api/teams/{teamId}/chat/messages")
    public ResponseEntity<ChatMessageResponse> sendMessage(
            @PathVariable UUID teamId,
            @Valid @RequestBody SendChatMessageRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(chatService.sendMessage(teamId, principal.id(), request));
    }

    @DeleteMapping("/api/chat/messages/{messageId}")
    public ResponseEntity<Void> deleteMessage(
            @PathVariable UUID messageId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        chatService.deleteMessage(messageId, principal.id());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/teams/{teamId}/chat/unread")
    public ChatUnreadSummaryResponse getUnread(
            @PathVariable UUID teamId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return chatService.getUnreadCounts(teamId, principal.id());
    }

    @PostMapping("/api/teams/{teamId}/chat/read")
    public ResponseEntity<Void> markRead(
            @PathVariable UUID teamId,
            @Valid @RequestBody MarkChatReadRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        chatService.markRead(teamId, principal.id(), request);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/api/teams/{teamId}/chat/typing")
    public ResponseEntity<Void> sendTyping(
            @PathVariable UUID teamId,
            @Valid @RequestBody ChatTypingRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        chatService.sendTyping(teamId, principal.id(), request);
        return ResponseEntity.noContent().build();
    }
}
