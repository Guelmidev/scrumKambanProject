package com.agileorganizer.user;

import com.agileorganizer.item.BacklogItem;
import com.agileorganizer.item.BacklogItemRepository;
import com.agileorganizer.item.ItemDependency;
import com.agileorganizer.item.ItemDependencyRepository;
import com.agileorganizer.item.ItemStatus;
import com.agileorganizer.notification.NotificationRepository;
import com.agileorganizer.project.Project;
import com.agileorganizer.project.ProjectRepository;
import com.agileorganizer.team.TeamMember;
import com.agileorganizer.team.TeamMemberRepository;
import com.agileorganizer.team.TeamRole;
import com.agileorganizer.user.dto.MyWorkItemSummary;
import com.agileorganizer.user.dto.MyWorkResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.*;

@Service
public class MyWorkService {

    private final TeamMemberRepository teamMemberRepository;
    private final ProjectRepository projectRepository;
    private final BacklogItemRepository backlogItemRepository;
    private final ItemDependencyRepository itemDependencyRepository;
    private final NotificationRepository notificationRepository;

    public MyWorkService(TeamMemberRepository teamMemberRepository,
                         ProjectRepository projectRepository,
                         BacklogItemRepository backlogItemRepository,
                         ItemDependencyRepository itemDependencyRepository,
                         NotificationRepository notificationRepository) {
        this.teamMemberRepository = teamMemberRepository;
        this.projectRepository = projectRepository;
        this.backlogItemRepository = backlogItemRepository;
        this.itemDependencyRepository = itemDependencyRepository;
        this.notificationRepository = notificationRepository;
    }

    @Transactional(readOnly = true)
    public MyWorkResponse getMyWork(UUID userId) {
        long unreadCount = notificationRepository.countByUserIdAndIsReadFalse(userId);
        List<TeamMember> memberships = teamMemberRepository.findByUserIdWithTeam(userId);
        if (memberships.isEmpty()) {
            return new MyWorkResponse(List.of(), List.of(), List.of(), List.of(), List.of(), unreadCount);
        }

        Map<UUID, TeamRole> roleByTeam = new HashMap<>();
        for (TeamMember tm : memberships) {
            roleByTeam.put(tm.getTeam().getId(), tm.getRole());
        }

        List<Project> projects = projectRepository.findByTeamIdIn(roleByTeam.keySet());
        if (projects.isEmpty()) {
            return new MyWorkResponse(List.of(), List.of(), List.of(), List.of(), List.of(), unreadCount);
        }

        List<UUID> projectIds = projects.stream().map(Project::getId).toList();
        List<BacklogItem> activeItems = backlogItemRepository.findActiveItemsByProjectIds(projectIds);

        List<UUID> assignedItemIds = activeItems.stream()
                .filter(i -> i.getAssignee() != null && userId.equals(i.getAssignee().getId()))
                .map(BacklogItem::getId)
                .toList();

        Map<UUID, Long> blockingCountMap = new HashMap<>();
        if (!assignedItemIds.isEmpty()) {
            List<ItemDependency> deps = itemDependencyRepository.findActiveDependentsByBlockerIds(assignedItemIds);
            for (ItemDependency dep : deps) {
                blockingCountMap.merge(dep.getDependsOn().getId(), 1L, Long::sum);
            }
        }

        Comparator<BacklogItem> sortOrder = Comparator
                .comparing(BacklogItem::getScheduledEnd, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(BacklogItem::getPriority, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(BacklogItem::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder()));

        activeItems = activeItems.stream().sorted(sortOrder).toList();

        Instant endOfTodayUtc = LocalDate.now(ZoneOffset.UTC)
                .atTime(LocalTime.MAX)
                .toInstant(ZoneOffset.UTC);

        List<MyWorkItemSummary> overdueAndDueToday = new ArrayList<>();
        List<MyWorkItemSummary> inProgress = new ArrayList<>();
        List<MyWorkItemSummary> awaitingMyReview = new ArrayList<>();
        List<MyWorkItemSummary> blockingOthers = new ArrayList<>();
        List<MyWorkItemSummary> assignedUpNext = new ArrayList<>();

        for (BacklogItem item : activeItems) {
            boolean isMine = item.getAssignee() != null && userId.equals(item.getAssignee().getId());
            long blockingCount = blockingCountMap.getOrDefault(item.getId(), 0L);
            UUID teamId = item.getProject().getTeam().getId();
            TeamRole myRole = roleByTeam.get(teamId);
            boolean canReview = myRole == TeamRole.OWNER || myRole == TeamRole.PO || myRole == TeamRole.SM;

            MyWorkItemSummary summary = toSummary(item, blockingCount);

            if (isMine) {
                boolean isOverdueOrToday = item.getScheduledEnd() != null
                        && !item.getScheduledEnd().isAfter(endOfTodayUtc);
                if (isOverdueOrToday) {
                    overdueAndDueToday.add(summary);
                }
                if (item.getStatus() == ItemStatus.IN_PROGRESS || item.getStatus() == ItemStatus.IN_REVIEW) {
                    inProgress.add(summary);
                }
                if (blockingCount > 0) {
                    blockingOthers.add(summary);
                }
                if (!isOverdueOrToday && (item.getStatus() == ItemStatus.TODO || item.getStatus() == ItemStatus.BACKLOG)) {
                    assignedUpNext.add(summary);
                }
            }

            if (canReview && item.getStatus() == ItemStatus.IN_REVIEW && !isMine) {
                awaitingMyReview.add(summary);
            }
        }

        return new MyWorkResponse(
                overdueAndDueToday,
                inProgress,
                awaitingMyReview,
                blockingOthers,
                assignedUpNext,
                unreadCount
        );
    }

    private MyWorkItemSummary toSummary(BacklogItem item, long blockingCount) {
        Project project = item.getProject();
        return new MyWorkItemSummary(
                item.getId(),
                project.getId(),
                project.getName(),
                project.getProjectKey(),
                project.getTeam().getId(),
                project.getTeam().getName(),
                item.getItemKey(),
                item.getTitle(),
                item.getType(),
                item.getStatus(),
                item.getPriority(),
                item.getStoryPoints(),
                Boolean.TRUE.equals(item.getIsBlocked()),
                item.getBlockReason(),
                item.getScheduledEnd(),
                item.getStatusChangedAt(),
                item.getAssignee() != null ? item.getAssignee().getName() : null,
                blockingCount
        );
    }
}
