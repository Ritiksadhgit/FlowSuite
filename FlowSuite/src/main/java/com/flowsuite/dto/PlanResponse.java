package com.flowsuite.dto;

import com.flowsuite.enums.SubscriptionPlan;
import com.flowsuite.util.PlanLimitPolicy;

import java.util.List;

public record PlanResponse(
        SubscriptionPlan plan,
        String displayName,
        String description,
        long monthlyPriceInr,
        long monthlyPriceMinorUnits,
        String currency,
        int maxSeats,
        int maxProjects,
        long monthlyApiRequests,
        int trialDays,
        List<String> features
) {
    public static PlanResponse from(SubscriptionPlan plan, String currency, int trialDays) {
        return new PlanResponse(
                plan,
                PlanLimitPolicy.getDisplayName(plan),
                PlanLimitPolicy.getDescription(plan),
                PlanLimitPolicy.getMonthlyPriceInr(plan),
                PlanLimitPolicy.getMonthlyPriceMinorUnits(plan),
                currency.toUpperCase(),
                PlanLimitPolicy.getMaxSeats(plan),
                PlanLimitPolicy.getMaxProjects(plan),
                PlanLimitPolicy.getMonthlyApiRequestLimit(plan),
                PlanLimitPolicy.isPaidPlan(plan) ? trialDays : 0,
                PlanLimitPolicy.getFeatures(plan)
        );
    }
}
