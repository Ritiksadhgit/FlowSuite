package com.flowsuite.util;

import com.flowsuite.enums.SubscriptionPlan;

import java.util.List;

/**
 * Defines pricing and resource quotas per subscription tier according to the FlowSuite PRD.
 */
public final class PlanLimitPolicy {

    private PlanLimitPolicy() {
    }

    public static int getMaxSeats(SubscriptionPlan plan) {
        return switch (plan) {
            case FREE -> 3;
            case STARTER -> 10;
            case PROFESSIONAL -> 50;
            case ENTERPRISE -> Integer.MAX_VALUE;
        };
    }

    public static int getMaxProjects(SubscriptionPlan plan) {
        return switch (plan) {
            case FREE -> 2;
            case STARTER -> 20;
            case PROFESSIONAL, ENTERPRISE -> Integer.MAX_VALUE;
        };
    }

    public static long getMonthlyApiRequestLimit(SubscriptionPlan plan) {
        return switch (plan) {
            case FREE -> 1_000L;
            case STARTER -> 10_000L;
            case PROFESSIONAL -> 100_000L;
            case ENTERPRISE -> 1_000_000L;
        };
    }

    public static long getMonthlyPriceInr(SubscriptionPlan plan) {
        return switch (plan) {
            case FREE -> 0L;
            case STARTER -> 499L;
            case PROFESSIONAL -> 999L;
            case ENTERPRISE -> 2_499L;
        };
    }

    public static long getMonthlyPriceMinorUnits(SubscriptionPlan plan) {
        return getMonthlyPriceInr(plan) * 100L;
    }

    public static String getDisplayName(SubscriptionPlan plan) {
        return switch (plan) {
            case FREE -> "Free";
            case STARTER -> "Starter";
            case PROFESSIONAL -> "Professional";
            case ENTERPRISE -> "Enterprise";
        };
    }

    public static String getDescription(SubscriptionPlan plan) {
        return switch (plan) {
            case FREE -> "For individuals and small teams getting started with FlowSuite.";
            case STARTER -> "For growing teams managing multiple client projects.";
            case PROFESSIONAL -> "For scaling organizations needing unlimited projects and higher API quotas.";
            case ENTERPRISE -> "For large organizations requiring unlimited seats, unlimited projects, and priority scale.";
        };
    }

    public static List<String> getFeatures(SubscriptionPlan plan) {
        return switch (plan) {
            case FREE -> List.of("Up to 3 team seats", "Up to 2 projects", "1,000 API requests/month");
            case STARTER -> List.of("Up to 10 team seats", "Up to 20 projects", "10,000 API requests/month");
            case PROFESSIONAL -> List.of("Up to 50 team seats", "Unlimited projects", "100,000 API requests/month");
            case ENTERPRISE -> List.of("Unlimited team seats", "Unlimited projects", "1,000,000 API requests/month");
        };
    }

    public static int getTierRank(SubscriptionPlan plan) {
        return switch (plan) {
            case FREE -> 0;
            case STARTER -> 1;
            case PROFESSIONAL -> 2;
            case ENTERPRISE -> 3;
        };
    }

    public static boolean isPaidPlan(SubscriptionPlan plan) {
        return plan != SubscriptionPlan.FREE;
    }
}
