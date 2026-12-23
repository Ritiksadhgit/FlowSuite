package com.flowsuite.dto;

import java.time.Instant;

import com.flowsuite.entity.Organization;
import com.flowsuite.enums.SubscriptionPlan;

public record OrganizationResponse(
        Long id,
        String name,
        String slug,
        SubscriptionPlan plan,
        boolean active,
        Instant createdAt
) {
    public static OrganizationResponse from(Organization organization) {
        return new OrganizationResponse(
                organization.getId(),
                organization.getName(),
                organization.getSlug(),
                organization.getPlan(),
                organization.isActive(),
                organization.getCreatedAt()
        );
    }
}
