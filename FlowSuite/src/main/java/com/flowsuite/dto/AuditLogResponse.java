package com.flowsuite.dto;

import com.flowsuite.entity.AuditLog;
import com.flowsuite.enums.AuditAction;
import com.flowsuite.enums.AuditEntityType;

import java.time.Instant;

public record AuditLogResponse(
        Long id,
        Long organizationId,
        Long userId,
        String actorEmail,
        AuditAction action,
        AuditEntityType entityType,
        Long entityId,
        String summary,
        String ipAddress,
        Instant createdAt
) {
    public static AuditLogResponse from(AuditLog auditLog) {
        return new AuditLogResponse(
                auditLog.getId(),
                auditLog.getOrganizationId(),
                auditLog.getUserId(),
                auditLog.getActorEmail(),
                auditLog.getAction(),
                auditLog.getEntityType(),
                auditLog.getEntityId(),
                auditLog.getSummary(),
                auditLog.getIpAddress(),
                auditLog.getCreatedAt()
        );
    }
}
