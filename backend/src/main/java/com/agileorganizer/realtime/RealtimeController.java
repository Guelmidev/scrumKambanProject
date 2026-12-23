package com.agileorganizer.realtime;

import com.agileorganizer.security.AuthenticatedUser;
import com.agileorganizer.security.TeamAccessGuard;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.UUID;

@RestController
@RequestMapping("/api/realtime")
public class RealtimeController {

    private final RealtimeHub realtimeHub;
    private final TeamAccessGuard teamAccessGuard;

    public RealtimeController(RealtimeHub realtimeHub, TeamAccessGuard teamAccessGuard) {
        this.realtimeHub = realtimeHub;
        this.teamAccessGuard = teamAccessGuard;
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@RequestParam(required = false) UUID teamId,
                             @RequestParam(required = false) UUID projectId,
                             @AuthenticationPrincipal AuthenticatedUser principal) {
        UUID resolvedTeamId = teamId;
        if (projectId != null) {
            TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectMembership(projectId, principal.id());
            UUID projectTeamId = ctx.project().getTeam().getId();
            if (teamId != null && !teamId.equals(projectTeamId)) {
                teamAccessGuard.requireMembership(teamId, principal.id());
            } else {
                resolvedTeamId = projectTeamId;
            }
        } else if (teamId != null) {
            teamAccessGuard.requireMembership(teamId, principal.id());
        }
        return realtimeHub.subscribe(principal.id(), resolvedTeamId, projectId);
    }
}
