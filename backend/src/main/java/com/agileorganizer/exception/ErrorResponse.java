package com.agileorganizer.exception;

import java.util.Map;

public record ErrorResponse(
        String code,
        String message,
        String actionHint,
        Map<String, Object> details
) {
}
