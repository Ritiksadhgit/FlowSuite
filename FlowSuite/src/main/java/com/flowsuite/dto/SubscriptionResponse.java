package com.flowsuite.dto;

import com.flowsuite.entity.Subscription;
import com.flowsuite.enums.SubscriptionPlan;
import com.flowsuite.enums.SubscriptionStatus;
import com.flowsuite.util.PlanLimitPolicy;

import java.time.Instant;

public record SubscriptionResponse(
        Long id,
        Long organizationId,
        SubscriptionPlan plan,
        SubscriptionStatus status,
        String stripeCustomerId,
        String stripeSubscriptionId,
        Instant trialStartAt,
        Instant trialEndAt,
        Instant currentPeriodStart,
        Instant currentPeriodEnd,
        Instant renewalDate,
        Instant canceledAt,
        boolean cancelAtPeriodEnd,
        long amountMinorUnits,
        String currency,
        int maxSeats,
        int maxProjects,
        long monthlyApiRequestLimit,
        Instant createdAt,
        Instant updatedAt
) {
    public static SubscriptionResponse from(Subscription subscription) {
        SubscriptionPlan activePlan = subscription.getPlan();
        return new SubscriptionResponse(
                subscription.getId(),
                subscription.getOrganization().getId(),
                activePlan,
                subscription.getStatus(),
                subscription.getStripeCustomerId(),
                subscription.getStripeSubscriptionId(),
                subscription.getTrialStartAt(),
                subscription.getTrialEndAt(),
                subscription.getCurrentPeriodStart(),
                subscription.getCurrentPeriodEnd(),
                subscription.getRenewalDate(),
                subscription.getCanceledAt(),
                subscription.isCancelAtPeriodEnd(),
                subscription.getAmountMinorUnits(),
                subscription.getCurrency(),
                PlanLimitPolicy.getMaxSeats(activePlan),
                PlanLimitPolicy.getMaxProjects(activePlan),
                PlanLimitPolicy.getMonthlyApiRequestLimit(activePlan),
                subscription.getCreatedAt(),
                subscription.getUpdatedAt()
        );
    }
}
