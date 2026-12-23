package com.flowsuite.dto;

import com.flowsuite.enums.SubscriptionPlan;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record CreateCheckoutSessionRequest(
        @NotNull(message = "Subscription plan is required")
        SubscriptionPlan plan,

        Boolean startTrial,

        @Pattern(regexp = "^https?://.*", message = "Success URL must be a valid http or https URL")
        String successUrl,

        @Pattern(regexp = "^https?://.*", message = "Cancel URL must be a valid http or https URL")
        String cancelUrl
) {
}
