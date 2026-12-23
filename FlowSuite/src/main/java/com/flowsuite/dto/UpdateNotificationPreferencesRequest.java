package com.flowsuite.dto;

public record UpdateNotificationPreferencesRequest(
        Boolean inAppEnabled,
        Boolean emailEnabled,
        Boolean teamNotificationsEnabled,
        Boolean projectNotificationsEnabled,
        Boolean taskNotificationsEnabled,
        Boolean billingNotificationsEnabled
) {
}
