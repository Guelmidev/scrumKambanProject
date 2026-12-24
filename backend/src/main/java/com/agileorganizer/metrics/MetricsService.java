package com.agileorganizer.metrics;

import com.agileorganizer.audit.AuditLog;
import com.agileorganizer.audit.AuditLogRepository;
import com.agileorganizer.exception.BusinessException;
import com.agileorganizer.item.BacklogItem;
import com.agileorganizer.item.BacklogItemRepository;
import com.agileorganizer.item.ItemDependency;
import com.agileorganizer.item.ItemDependencyRepository;
import com.agileorganizer.item.ItemStatus;
import com.agileorganizer.metrics.dto.AgingItemSummary;
import com.agileorganizer.metrics.dto.BurndownPoint;
import com.agileorganizer.metrics.dto.FlowMetricsResponse;
import com.agileorganizer.metrics.dto.HealthSignal;
import com.agileorganizer.metrics.dto.ProjectHealthResponse;
import com.agileorganizer.metrics.dto.SprintMetricsResponse;
import com.agileorganizer.metrics.dto.WeeklyThroughput;
import com.agileorganizer.security.TeamAccessGuard;
import com.agileorganizer.sprint.Sprint;
import com.agileorganizer.sprint.SprintRepository;
import com.agileorganizer.sprint.SprintStatus;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.time.temporal.WeekFields;
import java.util.*;

@Service
public class MetricsService {

    private final SprintRepository sprintRepository;
    private final BacklogItemRepository backlogItemRepository;
    private final AuditLogRepository auditLogRepository;
    private final ItemDependencyRepository itemDependencyRepository;
    private final TeamAccessGuard teamAccessGuard;

    public MetricsService(SprintRepository sprintRepository,
                          BacklogItemRepository backlogItemRepository,
                          AuditLogRepository auditLogRepository,
                          ItemDependencyRepository itemDependencyRepository,
                          TeamAccessGuard teamAccessGuard) {
        this.sprintRepository = sprintRepository;
        this.backlogItemRepository = backlogItemRepository;
        this.auditLogRepository = auditLogRepository;
        this.itemDependencyRepository = itemDependencyRepository;
        this.teamAccessGuard = teamAccessGuard;
    }

    @Transactional(readOnly = true)
    public SprintMetricsResponse getSprintMetrics(UUID sprintId, UUID userId) {
        Sprint sprint = sprintRepository.findById(sprintId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Sprint no encontrado.",
                        "Verifica el identificador del sprint."
                ));
        UUID projectId = sprint.getProject().getId();
        teamAccessGuard.requireProjectMembership(projectId, userId);

        List<BacklogItem> sprintItems = backlogItemRepository.findByProjectIdAndSprintIdAndDeletedAtIsNull(
                projectId, sprint.getId());

        // 1. Velocity of this sprint (V_s)
        int velocity = computeVelocity(sprintItems);

        // 2. Average velocity of last up to 3 CLOSED sprints (V_bar)
        List<Sprint> lastClosed = sprintRepository.findTop3ByProjectIdAndStatusOrderByClosedAtDesc(
                projectId, SprintStatus.CLOSED);
        double averageVelocity = 0.0;
        if (!lastClosed.isEmpty()) {
            int sumVelocities = 0;
            for (Sprint closed : lastClosed) {
                List<BacklogItem> closedItems = backlogItemRepository.findByProjectIdAndSprintIdAndDeletedAtIsNull(
                        projectId, closed.getId());
                sumVelocities += computeVelocity(closedItems);
            }
            averageVelocity = round2((double) sumVelocities / lastClosed.size());
        }

        // 3. Burndown ideal: B_ideal(d) = P_0 * (1 - d / D)
        int p0 = sprint.getInitialCommittedPoints() != null ? sprint.getInitialCommittedPoints() : 0;
        long totalDays = Math.max(0L, ChronoUnit.DAYS.between(sprint.getStartDate(), sprint.getEndDate()));

        List<BurndownPoint> ideal = new ArrayList<>();
        for (int d = 0; d <= totalDays; d++) {
            LocalDate date = sprint.getStartDate().plusDays(d);
            double value = totalDays == 0 ? p0 : p0 * (1.0 - ((double) d / (double) totalDays));
            ideal.add(new BurndownPoint(d, date, round2(Math.max(0.0, value))));
        }

        // 4. Burndown real reconstructed from audit_logs at end of each UTC day: B_real(d) = P_total(d) - P_done(d)
        List<AuditLog> projectLogs = auditLogRepository.findByProjectIdOrderByCreatedAtAsc(projectId);
        List<BacklogItem> allProjectItems = backlogItemRepository.findByProjectId(projectId);

        Map<UUID, BacklogItem> itemMap = new HashMap<>();
        for (BacklogItem item : allProjectItems) {
            itemMap.put(item.getId(), item);
        }

        // Group relevant logs per item
        Map<UUID, List<AuditLog>> logsByItem = new LinkedHashMap<>();
        Set<UUID> itemsWithSprintLogs = new HashSet<>();
        Set<UUID> itemsWithPointLogs = new HashSet<>();
        for (AuditLog log : projectLogs) {
            if (log.getItem() == null) {
                continue;
            }
            UUID itemId = log.getItem().getId();
            String field = log.getField();
            if ("sprintId".equals(field) || "storyPoints".equals(field) || "status".equals(field)) {
                logsByItem.computeIfAbsent(itemId, k -> new ArrayList<>()).add(log);
                if ("sprintId".equals(field)) {
                    itemsWithSprintLogs.add(itemId);
                }
                if ("storyPoints".equals(field)) {
                    itemsWithPointLogs.add(itemId);
                }
            }
        }

        // Candidate items: any item currently in sprint OR appearing in sprintId logs referencing this sprint
        Set<UUID> candidateItemIds = new LinkedHashSet<>();
        for (BacklogItem item : sprintItems) {
            candidateItemIds.add(item.getId());
        }
        String sprintIdStr = sprint.getId().toString();
        for (AuditLog log : projectLogs) {
            if (log.getItem() == null || !itemMap.containsKey(log.getItem().getId())) {
                continue;
            }
            if (sprintIdStr.equals(log.getSprintId() != null ? log.getSprintId().toString() : null)
                    || ("sprintId".equals(log.getField())
                    && (sprintIdStr.equals(log.getNewValue()) || sprintIdStr.equals(log.getOldValue())))) {
                candidateItemIds.add(log.getItem().getId());
            }
        }

        List<BurndownPoint> real = new ArrayList<>();
        for (int d = 0; d <= totalDays; d++) {
            LocalDate date = sprint.getStartDate().plusDays(d);
            Instant endOfDay = date.atTime(LocalTime.MAX).toInstant(ZoneOffset.UTC);

            int pTotal = 0;
            int pDone = 0;

            for (UUID itemId : candidateItemIds) {
                BacklogItem item = itemMap.get(itemId);
                if (item == null) {
                    continue;
                }
                // Skip items already soft-deleted before or on this day
                if (item.getDeletedAt() != null && !item.getDeletedAt().isAfter(endOfDay)) {
                    continue;
                }
                List<AuditLog> itemLogs = logsByItem.getOrDefault(itemId, List.of());

                UUID stateSprint = itemsWithSprintLogs.contains(itemId)
                        ? null
                        : (!item.getCreatedAt().isAfter(endOfDay) ? item.getSprintId() : null);
                Integer statePoints = itemsWithPointLogs.contains(itemId)
                        ? null
                        : item.getStoryPoints();
                String stateStatus = null;

                // Seed initial state from first oldValue when logs exist after endOfDay
                boolean hadSprintLogUpToDay = false;
                boolean hadPointsLogUpToDay = false;
                boolean hadStatusLogUpToDay = false;

                for (AuditLog log : itemLogs) {
                    if (log.getCreatedAt().isAfter(endOfDay)) {
                        // Use oldValue of the very first future log as initial state if no prior log occurred
                        if ("sprintId".equals(log.getField()) && !hadSprintLogUpToDay) {
                            stateSprint = parseUuid(log.getOldValue());
                            hadSprintLogUpToDay = true;
                        } else if ("storyPoints".equals(log.getField()) && !hadPointsLogUpToDay) {
                            statePoints = parseInt(log.getOldValue());
                            hadPointsLogUpToDay = true;
                        } else if ("status".equals(log.getField()) && !hadStatusLogUpToDay) {
                            stateStatus = log.getOldValue();
                            hadStatusLogUpToDay = true;
                        }
                        continue;
                    }
                    switch (log.getField()) {
                        case "sprintId" -> {
                            stateSprint = parseUuid(log.getNewValue());
                            hadSprintLogUpToDay = true;
                        }
                        case "storyPoints" -> {
                            statePoints = parseInt(log.getNewValue());
                            hadPointsLogUpToDay = true;
                        }
                        case "status" -> {
                            stateStatus = log.getNewValue();
                            hadStatusLogUpToDay = true;
                        }
                        default -> {
                        }
                    }
                }

                // If item was already created before endOfDay and had no sprint log setting it null
                if (!hadSprintLogUpToDay && !item.getCreatedAt().isAfter(endOfDay)) {
                    stateSprint = item.getSprintId();
                }
                if (!hadPointsLogUpToDay && item.getStoryPoints() != null && !item.getCreatedAt().isAfter(endOfDay)) {
                    statePoints = item.getStoryPoints();
                }
                if (!hadStatusLogUpToDay && !item.getCreatedAt().isAfter(endOfDay) && item.getStatus() != null) {
                    stateStatus = item.getStatus().name();
                }

                if (sprint.getId().equals(stateSprint)) {
                    int pts = statePoints != null ? statePoints : 0;
                    pTotal += pts;
                    if (ItemStatus.DONE.name().equals(stateStatus)) {
                        pDone += pts;
                    }
                }
            }

            double remaining = Math.max(0.0, pTotal - pDone);
            real.add(new BurndownPoint(d, date, round2(remaining)));
        }

        // 5. Scope Creep %: ((P_added + deltaP_estimates) / P_0) * 100 (0.0 if P_0 == 0)
        double scopeCreepPercent = 0.0;
        if (p0 > 0) {
            int pAdded = 0;
            Set<UUID> addedItemIds = new HashSet<>();
            for (BacklogItem item : sprintItems) {
                if (Boolean.TRUE.equals(item.getAddedAfterSprintStart())) {
                    pAdded += item.getStoryPoints() != null ? item.getStoryPoints() : 0;
                    addedItemIds.add(item.getId());
                }
            }

            int deltaEstimates = 0;
            Instant startedAt = sprint.getStartedAt();
            if (startedAt != null) {
                for (AuditLog log : projectLogs) {
                    if (log.getItem() == null || !"storyPoints".equals(log.getField())) {
                        continue;
                    }
                    if (!sprint.getId().equals(log.getSprintId())) {
                        continue;
                    }
                    if (addedItemIds.contains(log.getItem().getId())) {
                        continue; // Avoid double counting points for items added after sprint start
                    }
                    if (log.getCreatedAt().isBefore(startedAt)) {
                        continue;
                    }
                    Integer oldPts = parseInt(log.getOldValue());
                    Integer newPts = parseInt(log.getNewValue());
                    if (oldPts != null && newPts != null) {
                        deltaEstimates += (newPts - oldPts);
                    }
                }
            }
            scopeCreepPercent = round2(((double) (pAdded + deltaEstimates) / (double) p0) * 100.0);
        }

        return new SprintMetricsResponse(
                sprint.getId(),
                p0,
                velocity,
                averageVelocity,
                scopeCreepPercent,
                ideal,
                real
        );
    }

    @Transactional(readOnly = true)
    public FlowMetricsResponse getFlowMetrics(UUID projectId, UUID userId) {
        teamAccessGuard.requireProjectMembership(projectId, userId);

        List<BacklogItem> doneItems = backlogItemRepository.findByProjectIdAndStatusAndDeletedAtIsNull(
                projectId, ItemStatus.DONE);

        double totalLeadHours = 0.0;
        long leadCount = 0;
        double totalCycleHours = 0.0;
        long cycleCount = 0;
        Map<String, Long> throughputMap = new TreeMap<>();

        for (BacklogItem item : doneItems) {
            if (item.getCompletedAt() == null) {
                continue;
            }
            double leadHours = Duration.between(item.getCreatedAt(), item.getCompletedAt()).toSeconds() / 3600.0;
            totalLeadHours += Math.max(0.0, leadHours);
            leadCount++;

            if (item.getStartedAt() != null) {
                double cycleHours = Duration.between(item.getStartedAt(), item.getCompletedAt()).toSeconds() / 3600.0;
                totalCycleHours += Math.max(0.0, cycleHours);
                cycleCount++;
            }

            LocalDate completedDate = item.getCompletedAt().atZone(ZoneOffset.UTC).toLocalDate();
            int weekYear = completedDate.get(WeekFields.ISO.weekBasedYear());
            int weekNumber = completedDate.get(WeekFields.ISO.weekOfWeekBasedYear());
            String isoWeek = String.format("%04d-W%02d", weekYear, weekNumber);
            throughputMap.merge(isoWeek, 1L, Long::sum);
        }

        double avgLeadHours = leadCount > 0 ? round2(totalLeadHours / leadCount) : 0.0;
        double avgCycleHours = cycleCount > 0 ? round2(totalCycleHours / cycleCount) : 0.0;

        List<WeeklyThroughput> throughput = throughputMap.entrySet().stream()
                .map(e -> new WeeklyThroughput(e.getKey(), e.getValue()))
                .toList();

        return new FlowMetricsResponse(projectId, avgLeadHours, avgCycleHours, leadCount, throughput);
    }

    @Transactional(readOnly = true)
    public ProjectHealthResponse getProjectHealth(UUID projectId, UUID userId) {
        teamAccessGuard.requireProjectMembership(projectId, userId);

        List<BacklogItem> items = backlogItemRepository
                .findByProjectIdAndDeletedAtIsNullOrderByPositionAscCreatedAtAsc(projectId);
        Optional<Sprint> activeSprintOpt = sprintRepository.findByProjectIdAndStatus(projectId, SprintStatus.ACTIVE);
        UUID activeSprintId = activeSprintOpt.map(Sprint::getId).orElse(null);
        String activeSprintName = activeSprintOpt.map(Sprint::getName).orElse(null);

        Instant now = Instant.now();
        List<AgingItemSummary> agingItems = new ArrayList<>();
        int blockedCount = 0;
        int scopeCreepPoints = 0;
        Map<UUID, Integer> inProgressByAssignee = new HashMap<>();

        for (BacklogItem item : items) {
            if (item.getStatus() == ItemStatus.DONE) {
                continue;
            }
            if (Boolean.TRUE.equals(item.getIsBlocked())) {
                blockedCount++;
            }
            if (item.getStatus() == ItemStatus.IN_PROGRESS || item.getStatus() == ItemStatus.IN_REVIEW) {
                Instant ref = item.getStatusChangedAt() != null
                        ? item.getStatusChangedAt()
                        : (item.getStartedAt() != null ? item.getStartedAt() : item.getCreatedAt());
                if (ref != null) {
                    long ageDays = Duration.between(ref, now).toDays();
                    if (ageDays >= 3) {
                        agingItems.add(new AgingItemSummary(
                                item.getId(),
                                item.getItemKey(),
                                item.getTitle(),
                                item.getStatus(),
                                item.getAssignee() != null ? item.getAssignee().getName() : null,
                                ageDays
                        ));
                    }
                }
            }
            if (item.getStatus() == ItemStatus.IN_PROGRESS && item.getAssignee() != null) {
                inProgressByAssignee.merge(item.getAssignee().getId(), 1, Integer::sum);
            }
            if (activeSprintId != null
                    && activeSprintId.equals(item.getSprintId())
                    && Boolean.TRUE.equals(item.getAddedAfterSprintStart())
                    && item.getStoryPoints() != null) {
                scopeCreepPoints += item.getStoryPoints();
            }
        }

        agingItems.sort(Comparator.comparingLong(AgingItemSummary::ageDays).reversed());
        int agingWipCount = agingItems.size();

        Set<UUID> bottleneckBlockers = new HashSet<>();
        for (ItemDependency dep : itemDependencyRepository.findAllByProjectId(projectId)) {
            BacklogItem blockedItem = dep.getItem();
            BacklogItem blocker = dep.getDependsOn();
            if (blockedItem.getDeletedAt() == null && blockedItem.getStatus() != ItemStatus.DONE
                    && blocker.getDeletedAt() == null && blocker.getStatus() != ItemStatus.DONE) {
                bottleneckBlockers.add(blocker.getId());
            }
        }
        int bottleneckCount = bottleneckBlockers.size();

        int overloadedAssignees = (int) inProgressByAssignee.values().stream()
                .filter(c -> c >= 3)
                .count();

        String lang = resolveLang();
        List<HealthSignal> signals = new ArrayList<>();
        if (blockedCount > 0) {
            String title = switch (lang) {
                case "en" -> blockedCount == 1 ? "1 blocked task" : blockedCount + " blocked tasks";
                case "fr" -> blockedCount == 1 ? "1 tâche bloquée" : blockedCount + " tâches bloquées";
                default -> blockedCount == 1 ? "1 tarea bloqueada" : blockedCount + " tareas bloqueadas";
            };
            String detail = switch (lang) {
                case "en" -> "Review the blocking reason to unblock team flow.";
                case "fr" -> "Vérifiez la raison du blocage pour libérer le flux de l'équipe.";
                default -> "Revisa el motivo de bloqueo para liberar el flujo del equipo.";
            };
            signals.add(new HealthSignal(
                    blockedCount >= 3 ? "CRITICAL" : "WARN",
                    "BLOCKED_ITEMS",
                    title,
                    detail,
                    blockedCount
            ));
        }
        if (agingWipCount > 0) {
            long maxAge = agingItems.get(0).ageDays();
            String title = switch (lang) {
                case "en" -> agingWipCount == 1 ? "1 task stalled for ≥3 days" : agingWipCount + " tasks stalled for ≥3 days";
                case "fr" -> agingWipCount == 1 ? "1 tâche stagnante depuis ≥3 jours" : agingWipCount + " tâches stagnantes depuis ≥3 jours";
                default -> agingWipCount == 1 ? "1 tarea lleva ≥3 días sin moverse" : agingWipCount + " tareas llevan ≥3 días sin moverse";
            };
            String detail = switch (lang) {
                case "en" -> "Oldest has spent " + maxAge + " days in progress or review.";
                case "fr" -> "La plus ancienne est en cours ou en revue depuis " + maxAge + " jours.";
                default -> "La más antigua lleva " + maxAge + " días en progreso o revisión.";
            };
            signals.add(new HealthSignal(
                    maxAge >= 7 || agingWipCount >= 3 ? "CRITICAL" : "WARN",
                    "AGING_WIP",
                    title,
                    detail,
                    agingWipCount
            ));
        }
        if (scopeCreepPoints > 0) {
            String title = switch (lang) {
                case "en" -> "Scope creep: +" + scopeCreepPoints + " pts added";
                case "fr" -> "Scope creep : +" + scopeCreepPoints + " pts ajoutés";
                default -> "Scope creep: +" + scopeCreepPoints + " pts añadidos";
            };
            String detail = switch (lang) {
                case "en" -> "Points added after starting " + activeSprintName + ".";
                case "fr" -> "Points ajoutés après le démarrage de " + activeSprintName + ".";
                default -> "Puntos incorporados tras iniciar " + activeSprintName + ".";
            };
            signals.add(new HealthSignal(
                    "WARN",
                    "SCOPE_CREEP",
                    title,
                    detail,
                    scopeCreepPoints
            ));
        }
        if (bottleneckCount > 0) {
            String title = switch (lang) {
                case "en" -> bottleneckCount == 1 ? "1 blocker with dependent tasks" : bottleneckCount + " blockers with dependent tasks";
                case "fr" -> bottleneckCount == 1 ? "1 bloquant avec tâches dépendantes" : bottleneckCount + " bloquants avec tâches dépendantes";
                default -> bottleneckCount == 1 ? "1 bloqueador con tareas dependientes" : bottleneckCount + " bloqueadores con tareas dependientes";
            };
            String detail = switch (lang) {
                case "en" -> "Prioritize completing these tasks to unblock downstream work.";
                case "fr" -> "Priorisez ces tâches pour débloquer le travail en aval.";
                default -> "Prioriza completar estas tareas para desbloquear trabajo aguas abajo.";
            };
            signals.add(new HealthSignal(
                    "INFO",
                    "DEPENDENCY_BOTTLENECKS",
                    title,
                    detail,
                    bottleneckCount
            ));
        }
        if (overloadedAssignees > 0) {
            String title = switch (lang) {
                case "en" -> overloadedAssignees == 1 ? "1 person with ≥3 tasks in progress" : overloadedAssignees + " people with ≥3 tasks in progress";
                case "fr" -> overloadedAssignees == 1 ? "1 personne avec ≥3 tâches en cours" : overloadedAssignees + " personnes avec ≥3 tâches en cours";
                default -> overloadedAssignees == 1 ? "1 persona con ≥3 tareas en progreso" : overloadedAssignees + " personas con ≥3 tareas en progreso";
            };
            String detail = switch (lang) {
                case "en" -> "Limiting work in progress reduces context switching.";
                case "fr" -> "Limiter le travail en cours réduit le changement de contexte.";
                default -> "Limitar el trabajo en curso reduce cambios de contexto.";
            };
            signals.add(new HealthSignal(
                    "WARN",
                    "OVERLOADED_ASSIGNEE",
                    title,
                    detail,
                    overloadedAssignees
            ));
        }

        int score = 100
                - (10 * Math.min(agingWipCount, 4))
                - (12 * Math.min(blockedCount, 4))
                - (scopeCreepPoints > 0 ? 10 : 0)
                - (overloadedAssignees > 0 ? 10 : 0)
                - (bottleneckCount > 0 ? 8 : 0);
        score = Math.max(0, Math.min(100, score));

        String status = score >= 80 ? "HEALTHY" : (score >= 50 ? "AT_RISK" : "CRITICAL");

        return new ProjectHealthResponse(
                projectId,
                status,
                score,
                agingWipCount,
                blockedCount,
                scopeCreepPoints,
                activeSprintName,
                signals,
                agingItems
        );
    }

    private int computeVelocity(List<BacklogItem> items) {
        return items.stream()
                .filter(i -> i.getStatus() == ItemStatus.DONE && i.getStoryPoints() != null)
                .mapToInt(BacklogItem::getStoryPoints)
                .sum();
    }

    private UUID parseUuid(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(value.trim());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private Integer parseInt(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String resolveLang() {
        String lang = LocaleContextHolder.getLocale().getLanguage();
        if ("en".equalsIgnoreCase(lang)) return "en";
        if ("fr".equalsIgnoreCase(lang)) return "fr";
        return "es";
    }

    private double round2(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }
}
