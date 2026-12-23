package com.flowsuite.dto;

public record LimitUtilizationItem(
        long used,
        long limit,
        boolean unlimited,
        Long remaining,
        double utilizationPercent
) {
    public static LimitUtilizationItem of(long used, long limit, boolean unlimited) {
        if (unlimited || limit <= 0) {
            return new LimitUtilizationItem(used, -1L, true, null, 0.0);
        }
        long remaining = Math.max(0L, limit - used);
        double pct = Math.min(100.0, Math.round((used * 10000.0) / limit) / 100.0);
        return new LimitUtilizationItem(used, limit, false, remaining, pct);
    }
}
