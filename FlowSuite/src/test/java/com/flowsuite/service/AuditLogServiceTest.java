package com.flowsuite.service;

import com.flowsuite.dto.AuditLogResponse;
import com.flowsuite.dto.PagedResponse;
import com.flowsuite.entity.AuditLog;
import com.flowsuite.entity.Organization;
import com.flowsuite.entity.User;
import com.flowsuite.enums.AuditAction;
import com.flowsuite.enums.AuditEntityType;
import com.flowsuite.enums.Role;
import com.flowsuite.enums.SubscriptionPlan;
import com.flowsuite.exception.BadRequestException;
import com.flowsuite.exception.ResourceNotFoundException;
import com.flowsuite.repository.AuditLogRepository;
import com.flowsuite.security.UserPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuditLogServiceTest {

    @Mock
    private AuditLogRepository auditLogRepository;

    @InjectMocks
    private AuditLogService auditLogService;

    @BeforeEach
    void setUp() {
        Organization org = Organization.builder()
                .id(1L)
                .name("Acme Corp")
                .slug("acme-corp")
                .plan(SubscriptionPlan.FREE)
                .active(true)
                .build();
        User owner = User.builder()
                .id(10L)
                .organization(org)
                .fullName("Owner User")
                .email("owner@acme.com")
                .passwordHash("hash")
                .role(Role.OWNER)
                .active(true)
                .build();
        UserPrincipal principal = UserPrincipal.from(owner);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void recordEventRedactsPasswordsTokensAndStripeSecrets() {
        String raw = "Failed using Bearer eyJhbGciOi.payload.sig with password=MySecret123! key sk_test_51ABC123 whsec_abc999";

        auditLogService.recordEvent(
                1L,
                10L,
                "  owner@acme.com  ",
                AuditAction.USER_LOGIN_FAILED,
                AuditEntityType.USER,
                10L,
                raw
        );

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).save(captor.capture());

        AuditLog saved = captor.getValue();
        assertThat(saved.getOrganizationId()).isEqualTo(1L);
        assertThat(saved.getActorEmail()).isEqualTo("owner@acme.com");
        assertThat(saved.getSummary()).doesNotContain("MySecret123!");
        assertThat(saved.getSummary()).doesNotContain("eyJhbGciOi.payload.sig");
        assertThat(saved.getSummary()).doesNotContain("sk_test_51ABC123");
        assertThat(saved.getSummary()).doesNotContain("whsec_abc999");
        assertThat(saved.getSummary()).contains("Bearer [REDACTED]");
        assertThat(saved.getSummary()).contains("password=[REDACTED]");
        assertThat(saved.getSummary()).contains("[REDACTED_KEY]");
    }

    @Test
    void recordEventTruncatesLongSummarySafely() {
        String huge = "x".repeat(700);
        auditLogService.recordEvent(1L, 10L, "owner@acme.com", AuditAction.PROJECT_UPDATED, AuditEntityType.PROJECT, 5L, huge);

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).save(captor.capture());
        assertThat(captor.getValue().getSummary()).hasSize(500);
    }

    @Test
    void recordEventSwallowsPersistenceExceptionsToProtectCoreBusinessFlow() {
        doThrow(new RuntimeException("Simulated DB timeout"))
                .when(auditLogRepository).save(any(AuditLog.class));

        assertThatCode(() -> auditLogService.recordCurrentActorEvent(
                AuditAction.PROJECT_CREATED,
                AuditEntityType.PROJECT,
                99L,
                "Created project CORE"
        )).doesNotThrowAnyException();
    }

    @Test
    void getAuditLogsValidatesDateRangeSortAndAppliesTenantScope() {
        Instant now = Instant.now();
        Pageable invalidRangePageable = PageRequest.of(0, 10, Sort.by("createdAt").descending());

        assertThatThrownBy(() -> auditLogService.getAuditLogs(
                null, null, null, now, now.minus(1, ChronoUnit.HOURS), invalidRangePageable
        )).isInstanceOf(BadRequestException.class);

        Pageable invalidSortPageable = PageRequest.of(0, 10, Sort.by("summary").ascending());
        assertThatThrownBy(() -> auditLogService.getAuditLogs(
                null, null, null, null, null, invalidSortPageable
        )).isInstanceOf(BadRequestException.class);

        AuditLog logEntry = AuditLog.builder()
                .id(77L)
                .organizationId(1L)
                .userId(10L)
                .actorEmail("owner@acme.com")
                .action(AuditAction.PROJECT_CREATED)
                .entityType(AuditEntityType.PROJECT)
                .entityId(5L)
                .summary("Created project Core")
                .ipAddress("127.0.0.1")
                .createdAt(now)
                .build();
        Page<AuditLog> page = new PageImpl<>(List.of(logEntry), invalidRangePageable, 1);

        when(auditLogRepository.findAllByOrganizationIdWithFilters(
                eq(1L),
                eq(AuditAction.PROJECT_CREATED),
                eq(10L),
                eq(AuditEntityType.PROJECT),
                eq(now.minus(1, ChronoUnit.DAYS)),
                eq(now),
                eq(invalidRangePageable)
        )).thenReturn(page);

        PagedResponse<AuditLogResponse> response = auditLogService.getAuditLogs(
                AuditAction.PROJECT_CREATED,
                10L,
                AuditEntityType.PROJECT,
                now.minus(1, ChronoUnit.DAYS),
                now,
                invalidRangePageable
        );

        assertThat(response.content()).hasSize(1);
        assertThat(response.content().getFirst().id()).isEqualTo(77L);
        assertThat(response.content().getFirst().action()).isEqualTo(AuditAction.PROJECT_CREATED);
    }

    @Test
    void getAuditLogEnforcesTenantIsolation() {
        when(auditLogRepository.findByIdAndOrganizationId(88L, 1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> auditLogService.getAuditLog(88L))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
