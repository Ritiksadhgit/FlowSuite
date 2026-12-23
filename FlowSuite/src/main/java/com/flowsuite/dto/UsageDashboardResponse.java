package com.flowsuite.dto;

import com.flowsuite.enums.SubscriptionPlan;
import com.flowsuite.enums.SubscriptionStatus;

import java.time.Instant;

public record UsageDashboardResponse(
        Long organizationId,
        SubscriptionPlan plan,
        SubscriptionStatus subscriptionStatus,
        Instant renewalDate,
        Instant trialEndAt,
        long totalMembers,
        long activeMembers,
        long inactiveMembers,
        long totalProjects,
        long activeProjects,
        long completedProjects,
        long totalTasks,
        long pendingTasks,
        long inProgressTasks,
        long completedTasks,
        String currentBillingMonth,
        long monthlyApiRequestsUsed,
        LimitUtilizationItem seats,
        LimitUtilizationItem projects,
        LimitUtilizationItem apiRequests
) {
}
