package com.agileorganizer.metrics;

import com.agileorganizer.audit.AuditLog;
import com.agileorganizer.audit.AuditLogRepository;
import com.agileorganizer.exception.BusinessException;
import com.agileorganizer.item.BacklogItem;
import com.agileorganizer.item.BacklogItemRepository;
import com.agileorganizer.item.ItemStatus;
import com.agileorganizer.metrics.dto.BurndownPoint;
import com.agileorganizer.metrics.dto.FlowMetricsResponse;
import com.agileorganizer.metrics.dto.SprintMetricsResponse;
import com.agileorganizer.metrics.dto.WeeklyThroughput;
import com.agileorganizer.security.TeamAccessGuard;
import com.agileorganizer.sprint.Sprint;
import com.agileorganizer.sprint.SprintRepository;
import com.agileorganizer.sprint.SprintStatus;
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
    private final TeamAccessGuard teamAccessGuard;

    public MetricsService(SprintRepository sprintRepository,
                          BacklogItemRepository backlogItemRepository,
                          AuditLogRepository auditLogRepository,
                          TeamAccessGuard teamAccessGuard) {
        this.sprintRepository = sprintRepository;
        this.backlogItemRepository = backlogItemRepository;
        this.auditLogRepository = auditLogRepository;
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

    private double round2(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }
}
