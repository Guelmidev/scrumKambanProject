package com.agileorganizer.sprint;

import com.agileorganizer.security.AuthenticatedUser;
import com.agileorganizer.sprint.dto.*;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
public class SprintController {

    private final SprintService sprintService;

    public SprintController(SprintService sprintService) {
        this.sprintService = sprintService;
    }

    @GetMapping("/api/projects/{projectId}/sprints")
    public List<SprintResponse> listSprints(@PathVariable UUID projectId,
                                            @AuthenticationPrincipal AuthenticatedUser principal) {
        return sprintService.listSprints(projectId, principal.id());
    }

    @PostMapping("/api/projects/{projectId}/sprints")
    public ResponseEntity<SprintResponse> createSprint(@PathVariable UUID projectId,
                                                       @AuthenticationPrincipal AuthenticatedUser principal,
                                                       @Valid @RequestBody CreateSprintRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(sprintService.createSprint(projectId, principal.id(), request));
    }

    @PatchMapping("/api/sprints/{sprintId}")
    public SprintResponse updateSprint(@PathVariable UUID sprintId,
                                       @AuthenticationPrincipal AuthenticatedUser principal,
                                       @Valid @RequestBody UpdateSprintRequest request) {
        return sprintService.updateSprint(sprintId, principal.id(), request);
    }

    @DeleteMapping("/api/sprints/{sprintId}")
    public ResponseEntity<Void> deleteSprint(@PathVariable UUID sprintId,
                                             @AuthenticationPrincipal AuthenticatedUser principal) {
        sprintService.deleteSprint(sprintId, principal.id());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/api/sprints/{sprintId}/start")
    public SprintResponse startSprint(@PathVariable UUID sprintId,
                                      @AuthenticationPrincipal AuthenticatedUser principal) {
        return sprintService.startSprint(sprintId, principal.id());
    }

    @PostMapping("/api/sprints/{sprintId}/close")
    public SprintResponse closeSprint(@PathVariable UUID sprintId,
                                      @AuthenticationPrincipal AuthenticatedUser principal,
                                      @RequestBody(required = false) CloseSprintRequest request) {
        return sprintService.closeSprint(sprintId, principal.id(), request);
    }

    @GetMapping("/api/sprints/{sprintId}/retro")
    public List<RetroNoteResponse> listRetroNotes(@PathVariable UUID sprintId,
                                                  @AuthenticationPrincipal AuthenticatedUser principal) {
        return sprintService.listRetroNotes(sprintId, principal.id());
    }

    @PostMapping("/api/sprints/{sprintId}/retro")
    public ResponseEntity<RetroNoteResponse> addRetroNote(@PathVariable UUID sprintId,
                                                        @AuthenticationPrincipal AuthenticatedUser principal,
                                                        @Valid @RequestBody CreateRetroNoteRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(sprintService.addRetroNote(sprintId, principal.id(), request));
    }

    @PostMapping("/api/sprints/{sprintId}/retro/{noteId}/convert")
    public RetroNoteResponse convertRetroNote(@PathVariable UUID sprintId,
                                              @PathVariable UUID noteId,
                                              @AuthenticationPrincipal AuthenticatedUser principal) {
        return sprintService.convertRetroNoteToItem(sprintId, noteId, principal.id());
    }
}
