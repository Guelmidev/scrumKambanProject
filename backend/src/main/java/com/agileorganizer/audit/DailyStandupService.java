package com.agileorganizer.audit;

import com.agileorganizer.audit.dto.DailyStandupResponse;
import com.agileorganizer.audit.dto.DailyStandupResponse.StandupItemSummary;
import com.agileorganizer.item.BacklogItem;
import com.agileorganizer.item.BacklogItemRepository;
import com.agileorganizer.item.ItemStatus;
import com.agileorganizer.project.Project;
import com.agileorganizer.security.TeamAccessGuard;
import com.agileorganizer.user.User;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class DailyStandupService {

    private final AuditLogRepository auditLogRepository;
    private final BacklogItemRepository backlogItemRepository;
    private final TeamAccessGuard teamAccessGuard;

    public DailyStandupService(AuditLogRepository auditLogRepository,
                               BacklogItemRepository backlogItemRepository,
                               TeamAccessGuard teamAccessGuard) {
        this.auditLogRepository = auditLogRepository;
        this.backlogItemRepository = backlogItemRepository;
        this.teamAccessGuard = teamAccessGuard;
    }

    @Transactional(readOnly = true)
    public DailyStandupResponse generate(UUID projectId, UUID userId, String rawScope) {
        TeamAccessGuard.ProjectContext ctx = teamAccessGuard.requireProjectMembership(projectId, userId);
        Project project = ctx.project();
        User caller = ctx.membership().getUser();
        boolean teamScope = "team".equalsIgnoreCase(rawScope);
        String scope = teamScope ? "team" : "me";

        Instant now = Instant.now();
        LocalDate todayUtc = LocalDate.ofInstant(now, ZoneOffset.UTC);
        long lookbackHours = todayUtc.getDayOfWeek() == DayOfWeek.MONDAY ? 72L : 24L;
        Instant since = now.minus(lookbackHours, ChronoUnit.HOURS);

        List<BacklogItem> activeItems = backlogItemRepository
                .findByProjectIdAndDeletedAtIsNullOrderByPositionAscCreatedAtAsc(projectId);

        // 1. Yesterday: transitions to DONE or IN_REVIEW since lookback window + completedAt >= since
        Map<UUID, StandupItemSummary> yesterdayMap = new LinkedHashMap<>();
        List<AuditLog> transitions = auditLogRepository.findStatusTransitionsSince(projectId, since);
        for (AuditLog entry : transitions) {
            BacklogItem item = entry.getItem();
            if (item == null || item.getDeletedAt() != null) {
                continue;
            }
            String newVal = entry.getNewValue();
            if (!ItemStatus.DONE.name().equals(newVal) && !ItemStatus.IN_REVIEW.name().equals(newVal)) {
                continue;
            }
            if (!teamScope) {
                boolean isActor = entry.getActor() != null && userId.equals(entry.getActor().getId());
                boolean isAssignee = item.getAssignee() != null && userId.equals(item.getAssignee().getId());
                if (!isActor && !isAssignee) {
                    continue;
                }
            }
            yesterdayMap.putIfAbsent(item.getId(), toSummary(item));
        }

        for (BacklogItem item : activeItems) {
            if (item.getCompletedAt() != null && !item.getCompletedAt().isBefore(since)) {
                if (teamScope || isAssignedTo(item, userId)) {
                    yesterdayMap.putIfAbsent(item.getId(), toSummary(item));
                }
            }
        }

        // 2. Today: IN_PROGRESS non-deleted items
        List<StandupItemSummary> today = new ArrayList<>();
        // 3. Blockers: isBlocked && status != DONE
        List<StandupItemSummary> blockers = new ArrayList<>();
        for (BacklogItem item : activeItems) {
            if (!teamScope && !isAssignedTo(item, userId)) {
                continue;
            }
            if (item.getStatus() == ItemStatus.IN_PROGRESS) {
                today.add(toSummary(item));
            }
            if (Boolean.TRUE.equals(item.getIsBlocked()) && item.getStatus() != ItemStatus.DONE) {
                blockers.add(toSummary(item));
            }
        }

        List<StandupItemSummary> yesterday = List.copyOf(yesterdayMap.values());
        String markdown = buildMarkdown(project.getName(), scope, caller.getName(), todayUtc, yesterday, today, blockers);

        return new DailyStandupResponse(
                project.getId(),
                project.getName(),
                scope,
                caller.getName(),
                now,
                yesterday,
                today,
                blockers,
                markdown
        );
    }

    private boolean isAssignedTo(BacklogItem item, UUID userId) {
        return item.getAssignee() != null && userId.equals(item.getAssignee().getId());
    }

    private StandupItemSummary toSummary(BacklogItem item) {
        return new StandupItemSummary(
                item.getId(),
                item.getItemKey(),
                item.getTitle(),
                item.getStatus().name(),
                item.getAssignee() != null ? item.getAssignee().getName() : null,
                item.getBlockReason()
        );
    }

    private String buildMarkdown(String projectName,
                                 String scope,
                                 String authorName,
                                 LocalDate date,
                                 List<StandupItemSummary> yesterday,
                                 List<StandupItemSummary> today,
                                 List<StandupItemSummary> blockers) {
        boolean includeAssignee = "team".equals(scope);
        String lang = LocaleContextHolder.getLocale().getLanguage();
        boolean isEn = "en".equalsIgnoreCase(lang);
        boolean isFr = "fr".equalsIgnoreCase(lang);

        String header;
        if (isEn) {
            header = includeAssignee
                    ? "**Team Daily Standup — " + projectName + " (" + date + ")**"
                    : "**Daily Standup — " + authorName + " (" + date + ")**";
        } else if (isFr) {
            header = includeAssignee
                    ? "**Daily Standup d'équipe — " + projectName + " (" + date + ")**"
                    : "**Daily Standup — " + authorName + " (" + date + ")**";
        } else {
            header = includeAssignee
                    ? "**Daily Standup del equipo — " + projectName + " (" + date + ")**"
                    : "**Daily Standup — " + authorName + " (" + date + ")**";
        }

        StringBuilder sb = new StringBuilder();
        sb.append(header).append("\n\n");

        sb.append(isEn ? "**Yesterday**\n" : isFr ? "**Hier**\n" : "**Ayer**\n");
        appendItems(sb, yesterday, includeAssignee, false,
                isEn ? "_No completed items or review handoffs recorded._"
                        : isFr ? "_Aucune tâche terminée ni passée en revue._"
                        : "_Sin cierres o envíos a revisión registrados._");
        sb.append("\n");

        sb.append(isEn ? "**Today**\n" : isFr ? "**Aujourd'hui**\n" : "**Hoy**\n");
        appendItems(sb, today, includeAssignee, false,
                isEn ? "_No tasks in progress right now._"
                        : isFr ? "_Aucune tâche en cours pour le moment._"
                        : "_Sin tareas en progreso ahora mismo._");
        sb.append("\n");

        sb.append(isEn ? "**Blockers**\n" : isFr ? "**Blocages**\n" : "**Bloqueos**\n");
        appendItems(sb, blockers, includeAssignee, true,
                isEn ? "_No active blockers._"
                        : isFr ? "_Aucun blocage actif._"
                        : "_Sin bloqueos activos._");

        return sb.toString().trim();
    }

    private void appendItems(StringBuilder sb,
                             List<StandupItemSummary> items,
                             boolean includeAssignee,
                             boolean includeBlockReason,
                             String emptyText) {
        if (items.isEmpty()) {
            sb.append("- ").append(emptyText).append("\n");
            return;
        }
        for (StandupItemSummary item : items) {
            sb.append("- `").append(item.itemKey()).append("` ").append(item.title());
            if (includeAssignee && item.assigneeName() != null && !item.assigneeName().isBlank()) {
                sb.append(" (@").append(item.assigneeName()).append(")");
            }
            if (includeBlockReason && item.blockReason() != null && !item.blockReason().isBlank()) {
                sb.append(" — _").append(item.blockReason()).append("_");
            }
            sb.append("\n");
        }
    }
}
