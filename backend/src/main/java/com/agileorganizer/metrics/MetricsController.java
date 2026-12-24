package com.agileorganizer.metrics;

import com.agileorganizer.metrics.dto.FlowMetricsResponse;
import com.agileorganizer.metrics.dto.ProjectHealthResponse;
import com.agileorganizer.metrics.dto.SprintMetricsResponse;
import com.agileorganizer.security.AuthenticatedUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
public class MetricsController {

    private final MetricsService metricsService;

    public MetricsController(MetricsService metricsService) {
        this.metricsService = metricsService;
    }

    @GetMapping("/api/sprints/{sprintId}/metrics")
    public SprintMetricsResponse getSprintMetrics(@PathVariable UUID sprintId,
                                                  @AuthenticationPrincipal AuthenticatedUser principal) {
        return metricsService.getSprintMetrics(sprintId, principal.id());
    }

    @GetMapping("/api/projects/{projectId}/flow-metrics")
    public FlowMetricsResponse getFlowMetrics(@PathVariable UUID projectId,
                                              @AuthenticationPrincipal AuthenticatedUser principal) {
        return metricsService.getFlowMetrics(projectId, principal.id());
    }

    @GetMapping("/api/projects/{projectId}/health")
    public ProjectHealthResponse getProjectHealth(@PathVariable UUID projectId,
                                                  @AuthenticationPrincipal AuthenticatedUser principal) {
        return metricsService.getProjectHealth(projectId, principal.id());
    }
}
