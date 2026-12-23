package com.flowsuite.service;

import com.flowsuite.dto.AuditLogResponse;
import com.flowsuite.dto.PagedResponse;
import com.flowsuite.entity.AuditLog;
import com.flowsuite.enums.AuditAction;
import com.flowsuite.enums.AuditEntityType;
import com.flowsuite.exception.BadRequestException;
import com.flowsuite.exception.ResourceNotFoundException;
import com.flowsuite.repository.AuditLogRepository;
import com.flowsuite.security.TenantContext;
import com.flowsuite.security.UserPrincipal;
import com.flowsuite.util.RequestMetadataUtil;
import com.flowsuite.util.SortValidationUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.Set;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuditLogService {

    private static final int MAX_SUMMARY_LENGTH = 500;
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id", "createdAt", "action", "entityType", "userId"
    );
    private static final Pattern BEARER_PATTERN = Pattern.compile("(?i)bearer\\s+[a-z0-9._\\-]+");
    private static final Pattern SECRET_KEY_PATTERN = Pattern.compile("(?i)(sk_test_|sk_live_|whsec_|rk_test_|rk_live_)[a-z0-9_]+");
    private static final Pattern SENSITIVE_KV_PATTERN = Pattern.compile("(?i)(password|secret|token|apikey|api_key)\\s*[:=]\\s*\\S+");

    private final AuditLogRepository auditLogRepository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordEvent(
            Long organizationId,
            Long userId,
            String actorEmail,
            AuditAction action,
            AuditEntityType entityType,
            Long entityId,
            String summary
    ) {
        if (organizationId == null || action == null || entityType == null) {
            return;
        }
        try {
            AuditLog entry = AuditLog.builder()
                    .organizationId(organizationId)
                    .userId(userId)
                    .actorEmail(StringUtils.hasText(actorEmail) ? actorEmail.trim() : null)
                    .action(action)
                    .entityType(entityType)
                    .entityId(entityId)
                    .summary(sanitizeSummary(summary))
                    .ipAddress(RequestMetadataUtil.resolveClientIp())
                    .createdAt(Instant.now())
                    .build();
            auditLogRepository.save(entry);
        } catch (RuntimeException ex) {
            // Audit persistence failures must never abort or corrupt core business operations.
            log.error("Failed to persist audit log action={} entityType={} orgId={}: {}",
                    action, entityType, organizationId, ex.getMessage());
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordCurrentActorEvent(
            AuditAction action,
            AuditEntityType entityType,
            Long entityId,
            String summary
    ) {
        try {
            UserPrincipal principal = TenantContext.getCurrentPrincipal();
            recordEvent(
                    principal.getOrganizationId(),
                    principal.getUserId(),
                    principal.getEmail(),
                    action,
                    entityType,
                    entityId,
                    summary
            );
        } catch (RuntimeException ex) {
            log.warn("Could not resolve actor for audit action={}: {}", action, ex.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public PagedResponse<AuditLogResponse> getAuditLogs(
            AuditAction action,
            Long userId,
            AuditEntityType entityType,
            Instant from,
            Instant to,
            Pageable pageable
    ) {
        SortValidationUtil.validateSort(pageable, ALLOWED_SORT_FIELDS);
        if (from != null && to != null && to.isBefore(from)) {
            throw new BadRequestException("'to' timestamp cannot be earlier than 'from' timestamp");
        }

        Long organizationId = TenantContext.getCurrentOrganizationId();
        Page<AuditLog> page = auditLogRepository.findAllByOrganizationIdWithFilters(
                organizationId,
                action,
                userId,
                entityType,
                from,
                to,
                pageable
        );
        return PagedResponse.from(page.map(AuditLogResponse::from));
    }

    @Transactional(readOnly = true)
    public AuditLogResponse getAuditLog(Long auditLogId) {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        AuditLog auditLog = auditLogRepository.findByIdAndOrganizationId(auditLogId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Audit log not found"));
        return AuditLogResponse.from(auditLog);
    }

    String sanitizeSummary(String rawSummary) {
        if (!StringUtils.hasText(rawSummary)) {
            return "Action recorded";
        }
        String sanitized = BEARER_PATTERN.matcher(rawSummary.trim()).replaceAll("Bearer [REDACTED]");
        sanitized = SECRET_KEY_PATTERN.matcher(sanitized).replaceAll("[REDACTED_KEY]");
        sanitized = SENSITIVE_KV_PATTERN.matcher(sanitized).replaceAll("$1=[REDACTED]");
        return sanitized.length() > MAX_SUMMARY_LENGTH
                ? sanitized.substring(0, MAX_SUMMARY_LENGTH)
                : sanitized;
    }
}
