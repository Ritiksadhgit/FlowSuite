package com.flowsuite.dto;

import java.time.Instant;

public record MonthlyUsageResponse(
        Long organizationId,
        String usageYearMonth,
        long requestCount,
        long limitCount,
        double utilizationPercent,
        Instant lastRequestAt
) {
}
