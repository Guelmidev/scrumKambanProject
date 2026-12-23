package com.agileorganizer.chat;

import com.agileorganizer.chat.dto.ChatMessageResponse;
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

    @GetMapping("/api/teams/{teamId}/chat/messages")
    public List<ChatMessageResponse> listMessages(
            @PathVariable UUID teamId,
            @RequestParam(defaultValue = "TEAM") ChatChannelType channel,
            @RequestParam(required = false) UUID peerId,
            @RequestParam(defaultValue = "50") int limit,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return chatService.listMessages(teamId, principal.id(), channel, peerId, limit);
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
}
