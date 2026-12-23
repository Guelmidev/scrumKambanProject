package com.agileorganizer.item;

import com.agileorganizer.item.dto.*;
import com.agileorganizer.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
public class ItemController {

    private final ItemService itemService;

    public ItemController(ItemService itemService) {
        this.itemService = itemService;
    }

    @GetMapping("/api/projects/{projectId}/items")
    public List<BacklogItemResponse> listItems(@PathVariable UUID projectId,
                                               @RequestParam(required = false) ItemStatus status,
                                               @RequestParam(required = false) UUID assigneeId,
                                               @RequestParam(required = false) Boolean blocked,
                                               @RequestParam(required = false) String q,
                                               @RequestParam(required = false) UUID sprintId,
                                               @RequestParam(required = false) Integer page,
                                               @RequestParam(required = false) Integer size,
                                               @AuthenticationPrincipal AuthenticatedUser principal) {
        return itemService.listItems(projectId, principal.id(), status, assigneeId, blocked, q, sprintId, page, size);
    }

    @GetMapping("/api/items/{id}")
    public BacklogItemResponse getItem(@PathVariable UUID id,
                                       @AuthenticationPrincipal AuthenticatedUser principal) {
        return itemService.getItem(id, principal.id());
    }

    @PostMapping("/api/projects/{projectId}/items")
    public ResponseEntity<BacklogItemResponse> createItem(@PathVariable UUID projectId,
                                                          @AuthenticationPrincipal AuthenticatedUser principal,
                                                          @Valid @RequestBody CreateItemRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(itemService.createItem(projectId, principal.id(), request));
    }

    @PatchMapping("/api/items/{id}")
    public BacklogItemResponse updateItem(@PathVariable UUID id,
                                          @AuthenticationPrincipal AuthenticatedUser principal,
                                          @Valid @RequestBody UpdateItemRequest request) {
        return itemService.updateItem(id, principal.id(), request);
    }

    @DeleteMapping("/api/items/{id}")
    public ResponseEntity<Void> deleteItem(@PathVariable UUID id,
                                           @AuthenticationPrincipal AuthenticatedUser principal) {
        itemService.softDeleteItem(id, principal.id());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/api/items/{id}/restore")
    public BacklogItemResponse restoreItem(@PathVariable UUID id,
                                           @AuthenticationPrincipal AuthenticatedUser principal) {
        return itemService.restoreItem(id, principal.id());
    }

    @PatchMapping("/api/items/{id}/transition")
    public BacklogItemResponse transitionItem(@PathVariable UUID id,
                                              @AuthenticationPrincipal AuthenticatedUser principal,
                                              @Valid @RequestBody TransitionItemRequest request) {
        return itemService.transitionItem(id, principal.id(), request);
    }

    @PostMapping("/api/items/{id}/checklist")
    public ResponseEntity<ChecklistItemResponse> addChecklistItem(@PathVariable UUID id,
                                                                  @AuthenticationPrincipal AuthenticatedUser principal,
                                                                  @Valid @RequestBody CreateChecklistItemRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(itemService.addChecklistItem(id, principal.id(), request));
    }

    @PatchMapping("/api/checklist/{checkId}")
    public ChecklistItemResponse updateChecklistItem(@PathVariable UUID checkId,
                                                     @AuthenticationPrincipal AuthenticatedUser principal,
                                                     @Valid @RequestBody UpdateChecklistItemRequest request) {
        return itemService.updateChecklistItem(checkId, principal.id(), request);
    }

    @DeleteMapping("/api/checklist/{checkId}")
    public ResponseEntity<Void> deleteChecklistItem(@PathVariable UUID checkId,
                                                    @AuthenticationPrincipal AuthenticatedUser principal) {
        itemService.deleteChecklistItem(checkId, principal.id());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/api/items/{id}/comments")
    public ResponseEntity<CommentResponse> addComment(@PathVariable UUID id,
                                                      @AuthenticationPrincipal AuthenticatedUser principal,
                                                      @Valid @RequestBody CreateCommentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(itemService.addComment(id, principal.id(), request));
    }

    @PatchMapping("/api/comments/{commentId}")
    public CommentResponse updateComment(@PathVariable UUID commentId,
                                         @AuthenticationPrincipal AuthenticatedUser principal,
                                         @Valid @RequestBody CreateCommentRequest request) {
        return itemService.updateComment(commentId, principal.id(), request);
    }

    @DeleteMapping("/api/comments/{commentId}")
    public ResponseEntity<Void> deleteComment(@PathVariable UUID commentId,
                                              @AuthenticationPrincipal AuthenticatedUser principal) {
        itemService.deleteComment(commentId, principal.id());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/api/items/{id}/dependencies")
    public ResponseEntity<BacklogItemResponse> addDependency(@PathVariable UUID id,
                                                             @AuthenticationPrincipal AuthenticatedUser principal,
                                                             @Valid @RequestBody AddDependencyRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(itemService.addDependency(id, request.dependsOnItemId(), principal.id()));
    }

    @DeleteMapping("/api/items/{id}/dependencies/{dependsOnId}")
    public BacklogItemResponse removeDependency(@PathVariable UUID id,
                                                @PathVariable UUID dependsOnId,
                                                @AuthenticationPrincipal AuthenticatedUser principal) {
        return itemService.removeDependency(id, dependsOnId, principal.id());
    }
}
