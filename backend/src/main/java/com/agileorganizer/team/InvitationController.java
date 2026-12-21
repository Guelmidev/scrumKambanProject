package com.agileorganizer.team;

import com.agileorganizer.security.AuthenticatedUser;
import com.agileorganizer.team.dto.AcceptInvitationRequest;
import com.agileorganizer.team.dto.TeamMemberResponse;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/invitations")
public class InvitationController {

    private final TeamService teamService;

    public InvitationController(TeamService teamService) {
        this.teamService = teamService;
    }

    @PostMapping("/accept")
    public TeamMemberResponse acceptInvitation(@AuthenticationPrincipal AuthenticatedUser principal,
                                               @Valid @RequestBody AcceptInvitationRequest request) {
        return teamService.acceptInvitation(principal.id(), request);
    }
}
