package com.agileorganizer.metrics.dto;

import java.time.LocalDate;

public record BurndownPoint(
        int day,
        LocalDate date,
        double value
) {
}
