package com.agileorganizer.team;

import com.agileorganizer.user.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
public class InvitationResolutionService {

    private final TeamInvitationRepository teamInvitationRepository;
    private final TeamMemberRepository teamMemberRepository;

    public InvitationResolutionService(TeamInvitationRepository teamInvitationRepository,
                                       TeamMemberRepository teamMemberRepository) {
        this.teamInvitationRepository = teamInvitationRepository;
        this.teamMemberRepository = teamMemberRepository;
    }

    @Transactional
    public int resolvePendingEmailInvitations(User user) {
        List<TeamInvitation> pending = teamInvitationRepository
                .findByTargetEmailIgnoreCaseAndTypeAndStatus(
                        user.getEmail(), InvitationType.EMAIL, InvitationStatus.ACTIVE);

        Instant now = Instant.now();
        int joined = 0;

        for (TeamInvitation invitation : pending) {
            if (invitation.getExpiresAt() != null && invitation.getExpiresAt().isBefore(now)) {
                invitation.setStatus(InvitationStatus.EXPIRED);
                teamInvitationRepository.save(invitation);
                continue;
            }
            if (invitation.getMaxUses() != null && invitation.getUsedCount() >= invitation.getMaxUses()) {
                invitation.setStatus(InvitationStatus.EXPIRED);
                teamInvitationRepository.save(invitation);
                continue;
            }

            if (!teamMemberRepository.existsByTeamIdAndUserId(invitation.getTeam().getId(), user.getId())) {
                TeamMember member = new TeamMember();
                member.setTeam(invitation.getTeam());
                member.setUser(user);
                member.setRole(invitation.getRole());
                member.setJoinedAt(now);
                teamMemberRepository.save(member);
                joined++;
            }

            invitation.setUsedCount(invitation.getUsedCount() + 1);
            invitation.setStatus(InvitationStatus.ACCEPTED);
            teamInvitationRepository.save(invitation);
        }

        return joined;
    }
}
