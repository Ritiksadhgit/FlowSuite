package com.flowsuite.service;

import com.flowsuite.dto.OrganizationResponse;
import com.flowsuite.dto.UpdateOrganizationRequest;
import com.flowsuite.entity.Organization;
import com.flowsuite.enums.Role;
import com.flowsuite.enums.SubscriptionPlan;
import com.flowsuite.exception.ResourceNotFoundException;
import com.flowsuite.repository.OrganizationRepository;
import com.flowsuite.security.UserPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrganizationServiceTest {

    @Mock
    private OrganizationRepository organizationRepository;
    @Mock
    private AuditLogService auditLogService;

    @InjectMocks
    private OrganizationService organizationService;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createOrganizationGeneratesSlugAndDefaultsToFreePlan() {
        when(organizationRepository.existsBySlug("acme-labs")).thenReturn(false);
        when(organizationRepository.save(any(Organization.class))).thenAnswer(invocation -> {
            Organization org = invocation.getArgument(0);
            org.setId(1L);
            return org;
        });

        Organization created = organizationService.createOrganization("  Acme Labs  ");

        assertThat(created.getId()).isEqualTo(1L);
        assertThat(created.getName()).isEqualTo("Acme Labs");
        assertThat(created.getSlug()).isEqualTo("acme-labs");
        assertThat(created.getPlan()).isEqualTo(SubscriptionPlan.FREE);
        assertThat(created.isActive()).isTrue();
    }

    @Test
    void createOrganizationAppendsSuffixWhenSlugAlreadyExists() {
        when(organizationRepository.existsBySlug("acme-labs")).thenReturn(true);
        when(organizationRepository.existsBySlug(startsWith("acme-labs-"))).thenReturn(false);
        when(organizationRepository.save(any(Organization.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Organization created = organizationService.createOrganization("Acme Labs");

        assertThat(created.getSlug()).startsWith("acme-labs-");
        assertThat(created.getSlug().length()).isGreaterThan("acme-labs-".length());
    }

    @Test
    void getCurrentOrganizationReadsFromTenantContextOnly() {
        authenticateAs(10L, 42L, Role.MEMBER);
        Organization org = Organization.builder()
                .id(42L)
                .name("Tenant 42")
                .slug("tenant-42")
                .plan(SubscriptionPlan.STARTER)
                .active(true)
                .build();
        when(organizationRepository.findById(42L)).thenReturn(Optional.of(org));

        OrganizationResponse response = organizationService.getCurrentOrganization();

        assertThat(response.id()).isEqualTo(42L);
        assertThat(response.name()).isEqualTo("Tenant 42");
        assertThat(response.plan()).isEqualTo(SubscriptionPlan.STARTER);
    }

    @Test
    void updateCurrentOrganizationTrimsAndPersistsName() {
        authenticateAs(10L, 42L, Role.OWNER);
        Organization org = Organization.builder()
                .id(42L)
                .name("Old Name")
                .slug("old-name")
                .plan(SubscriptionPlan.FREE)
                .active(true)
                .build();
        when(organizationRepository.findById(42L)).thenReturn(Optional.of(org));
        when(organizationRepository.save(any(Organization.class))).thenAnswer(invocation -> invocation.getArgument(0));

        OrganizationResponse response = organizationService.updateCurrentOrganization(
                new UpdateOrganizationRequest("  New Workspace  ")
        );

        assertThat(response.name()).isEqualTo("New Workspace");
        assertThat(response.slug()).isEqualTo("old-name");
    }

    @Test
    void getCurrentOrganizationThrowsWhenMissing() {
        authenticateAs(10L, 999L, Role.OWNER);
        when(organizationRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> organizationService.getCurrentOrganization())
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private void authenticateAs(Long userId, Long orgId, Role role) {
        UserPrincipal principal = new UserPrincipal(
                userId,
                orgId,
                "user@example.com",
                "hash",
                role,
                true
        );
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );
    }
}
