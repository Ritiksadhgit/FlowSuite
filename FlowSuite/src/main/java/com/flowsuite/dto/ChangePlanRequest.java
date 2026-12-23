package com.flowsuite.dto;

import com.flowsuite.enums.SubscriptionPlan;
import jakarta.validation.constraints.NotNull;

public record ChangePlanRequest(
        @NotNull(message = "Target subscription plan is required")
        SubscriptionPlan targetPlan,

        Boolean startTrial
) {
}
