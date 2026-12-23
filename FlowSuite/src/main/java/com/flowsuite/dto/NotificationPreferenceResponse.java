package com.flowsuite.dto;

import com.flowsuite.entity.NotificationPreference;

import java.time.Instant;

public record NotificationPreferenceResponse(
        Long organizationId,
        Long userId,
        boolean inAppEnabled,
        boolean emailEnabled,
        boolean teamNotificationsEnabled,
        boolean projectNotificationsEnabled,
        boolean taskNotificationsEnabled,
        boolean billingNotificationsEnabled,
        Instant updatedAt
) {
    public static NotificationPreferenceResponse from(NotificationPreference pref) {
        return new NotificationPreferenceResponse(
                pref.getOrganizationId(),
                pref.getUserId(),
                pref.isInAppEnabled(),
                pref.isEmailEnabled(),
                pref.isTeamNotificationsEnabled(),
                pref.isProjectNotificationsEnabled(),
                pref.isTaskNotificationsEnabled(),
                pref.isBillingNotificationsEnabled(),
                pref.getUpdatedAt()
        );
    }
}
