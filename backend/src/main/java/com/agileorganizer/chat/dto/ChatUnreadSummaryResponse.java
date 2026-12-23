package com.agileorganizer.chat.dto;

import java.util.Map;

public record ChatUnreadSummaryResponse(long totalUnread, Map<String, Long> byScope) {
}
