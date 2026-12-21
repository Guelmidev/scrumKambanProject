package com.agileorganizer.github;

import com.agileorganizer.item.dto.BacklogItemResponse;
import com.agileorganizer.security.AuthenticatedUser;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
public class GitHubWebhookController {

    private final GitHubWebhookService webhookService;

    public GitHubWebhookController(GitHubWebhookService webhookService) {
        this.webhookService = webhookService;
    }

    @PostMapping("/api/webhooks/github/{projectId}")
    public ResponseEntity<Map<String, Object>> receiveWebhook(
            @PathVariable UUID projectId,
            @RequestHeader(value = "X-GitHub-Event", required = false) String eventType,
            @RequestHeader(value = "X-GitHub-Delivery", required = false) String deliveryId,
            @RequestHeader(value = "X-Hub-Signature-256", required = false) String signature,
            @RequestBody(required = false) byte[] rawBody) {
        Map<String, Object> result = webhookService.processWebhook(projectId, eventType, deliveryId, signature, rawBody);
        return ResponseEntity.ok(result);
    }

    @PostMapping("/api/items/{id}/commits/{linkId}/confirm")
    public BacklogItemResponse confirmCommitLink(
            @PathVariable UUID id,
            @PathVariable UUID linkId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return webhookService.confirmCommitLink(id, linkId, principal.id());
    }
}
