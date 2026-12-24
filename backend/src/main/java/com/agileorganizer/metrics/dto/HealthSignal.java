package com.agileorganizer.metrics.dto;

public record HealthSignal(
        String severity,
        String code,
        String title,
        String detail,
        int count
) {
}
