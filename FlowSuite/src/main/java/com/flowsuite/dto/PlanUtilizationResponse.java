package com.flowsuite.dto;

import com.flowsuite.enums.SubscriptionPlan;
import com.flowsuite.enums.SubscriptionStatus;

public record PlanUtilizationResponse(
        Long organizationId,
        SubscriptionPlan plan,
        SubscriptionStatus subscriptionStatus,
        LimitUtilizationItem seats,
        LimitUtilizationItem projects,
        LimitUtilizationItem apiRequests
) {
}
