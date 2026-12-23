package com.flowsuite.controller;

import com.flowsuite.dto.AuditLogResponse;
import com.flowsuite.dto.PagedResponse;
import com.flowsuite.enums.AuditAction;
import com.flowsuite.enums.AuditEntityType;
import com.flowsuite.service.AuditLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

@RestController
@RequestMapping("/api/v1/audit-logs")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
public class AuditController {

    private final AuditLogService auditLogService;

    @GetMapping
    public ResponseEntity<PagedResponse<AuditLogResponse>> getAuditLogs(
            @RequestParam(required = false) AuditAction action,
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) AuditEntityType entityType,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(auditLogService.getAuditLogs(action, userId, entityType, from, to, pageable));
    }

    @GetMapping("/{auditLogId}")
    public ResponseEntity<AuditLogResponse> getAuditLog(@PathVariable Long auditLogId) {
        return ResponseEntity.ok(auditLogService.getAuditLog(auditLogId));
    }
}
