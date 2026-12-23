package com.flowsuite.dto;

public record WebhookAckResponse(
        boolean received,
        String eventId,
        String eventType,
        boolean duplicate,
        String message
) {
}
