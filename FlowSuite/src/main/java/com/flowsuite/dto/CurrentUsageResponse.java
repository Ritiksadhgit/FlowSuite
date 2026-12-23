package com.flowsuite.dto;

import com.flowsuite.enums.SubscriptionPlan;
import com.flowsuite.enums.SubscriptionStatus;

import java.time.Instant;

public record CurrentUsageResponse(
        Long organizationId,
        String usageYearMonth,
        SubscriptionPlan plan,
        SubscriptionStatus subscriptionStatus,
        long apiRequestsUsed,
        long apiRequestsLimit,
        long remainingApiRequests,
        double apiUtilizationPercent,
        long activeSeats,
        long maxSeats,
        long totalProjects,
        long maxProjects,
        Instant lastRequestAt
) {
}
