package com.agileorganizer.team;

import com.agileorganizer.security.AuthenticatedUser;
import com.agileorganizer.team.dto.*;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/teams")
public class TeamController {

    private final TeamService teamService;

    public TeamController(TeamService teamService) {
        this.teamService = teamService;
    }

    @PostMapping
    public ResponseEntity<TeamResponse> createTeam(@AuthenticationPrincipal AuthenticatedUser principal,
                                                   @Valid @RequestBody CreateTeamRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(teamService.createTeam(principal.id(), request));
    }

    @GetMapping
    public List<TeamResponse> listTeams(@AuthenticationPrincipal AuthenticatedUser principal) {
        return teamService.listUserTeams(principal.id());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteTeam(@PathVariable UUID id,
                                           @AuthenticationPrincipal AuthenticatedUser principal) {
        teamService.deleteTeam(id, principal.id());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/invitations")
    public ResponseEntity<InvitationResponse> createInvitation(@PathVariable UUID id,
                                                               @AuthenticationPrincipal AuthenticatedUser principal,
                                                               @Valid @RequestBody CreateInvitationRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(teamService.createInvitation(id, principal.id(), request));
    }

    @DeleteMapping("/{id}/invitations/{invId}")
    public ResponseEntity<Void> revokeInvitation(@PathVariable UUID id,
                                                 @PathVariable UUID invId,
                                                 @AuthenticationPrincipal AuthenticatedUser principal) {
        teamService.revokeInvitation(id, invId, principal.id());
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/members/{userId}/role")
    public TeamMemberResponse updateMemberRole(@PathVariable UUID id,
                                               @PathVariable UUID userId,
                                               @AuthenticationPrincipal AuthenticatedUser principal,
                                               @Valid @RequestBody UpdateMemberRoleRequest request) {
        return teamService.updateMemberRole(id, userId, principal.id(), request);
    }

    @DeleteMapping("/{id}/members/{userId}")
    public ResponseEntity<Void> removeMember(@PathVariable UUID id,
                                             @PathVariable UUID userId,
                                             @AuthenticationPrincipal AuthenticatedUser principal) {
        teamService.removeMember(id, userId, principal.id());
        return ResponseEntity.noContent().build();
    }
}
