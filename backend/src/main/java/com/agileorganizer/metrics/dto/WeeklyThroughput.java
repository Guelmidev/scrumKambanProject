package com.agileorganizer.metrics.dto;

public record WeeklyThroughput(
        String week,
        long completedCount
) {
}
