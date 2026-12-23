package com.flowsuite.service;

import com.flowsuite.dto.OrganizationResponse;
import com.flowsuite.dto.UpdateOrganizationRequest;
import com.flowsuite.entity.Organization;
import com.flowsuite.enums.AuditAction;
import com.flowsuite.enums.AuditEntityType;
import com.flowsuite.enums.SubscriptionPlan;
import com.flowsuite.exception.ResourceNotFoundException;
import com.flowsuite.repository.OrganizationRepository;
import com.flowsuite.security.TenantContext;
import com.flowsuite.util.SlugUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OrganizationService {

    private final OrganizationRepository organizationRepository;
    private final AuditLogService auditLogService;

    @Transactional
    public Organization createOrganization(String organizationName) {
        String uniqueSlug = generateUniqueSlug(organizationName);
        Organization organization = Organization.builder()
                .name(organizationName.trim())
                .slug(uniqueSlug)
                .plan(SubscriptionPlan.FREE)
                .active(true)
                .build();
        return organizationRepository.save(organization);
    }

    @Transactional(readOnly = true)
    public OrganizationResponse getCurrentOrganization() {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Organization organization = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));
        return OrganizationResponse.from(organization);
    }

    @Transactional
    public OrganizationResponse updateCurrentOrganization(UpdateOrganizationRequest request) {
        Long organizationId = TenantContext.getCurrentOrganizationId();
        Organization organization = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));
        organization.setName(request.name().trim());
        Organization saved = organizationRepository.save(organization);
        auditLogService.recordCurrentActorEvent(
                AuditAction.ORGANIZATION_UPDATED,
                AuditEntityType.ORGANIZATION,
                saved.getId(),
                "Updated organization name to '" + saved.getName() + "'"
        );
        return OrganizationResponse.from(saved);
    }

    private String generateUniqueSlug(String organizationName) {
        String baseSlug = SlugUtil.toSlug(organizationName);
        if (!organizationRepository.existsBySlug(baseSlug)) {
            return baseSlug;
        }
        for (int attempt = 1; attempt <= 5; attempt++) {
            String candidate = baseSlug + "-" + UUID.randomUUID().toString().substring(0, 6);
            if (!organizationRepository.existsBySlug(candidate)) {
                return candidate;
            }
        }
        return baseSlug + "-" + System.currentTimeMillis();
    }
}
