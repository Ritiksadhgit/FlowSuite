package com.flowsuite.dto;

import com.flowsuite.entity.Notification;
import com.flowsuite.enums.AuditEntityType;
import com.flowsuite.enums.NotificationStatus;
import com.flowsuite.enums.NotificationType;

import java.time.Instant;

public record NotificationResponse(
        Long id,
        Long organizationId,
        Long recipientUserId,
        String title,
        String message,
        NotificationType type,
        NotificationStatus status,
        boolean read,
        AuditEntityType relatedEntityType,
        Long relatedEntityId,
        Instant readAt,
        Instant createdAt
) {
    public static NotificationResponse from(Notification notification) {
        return new NotificationResponse(
                notification.getId(),
                notification.getOrganizationId(),
                notification.getRecipientUserId(),
                notification.getTitle(),
                notification.getMessage(),
                notification.getType(),
                notification.getStatus(),
                notification.isRead(),
                notification.getRelatedEntityType(),
                notification.getRelatedEntityId(),
                notification.getReadAt(),
                notification.getCreatedAt()
        );
    }
}
