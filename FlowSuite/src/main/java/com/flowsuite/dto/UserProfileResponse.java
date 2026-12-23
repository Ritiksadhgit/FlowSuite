package com.flowsuite.dto;

public record UserProfileResponse(
        UserResponse user,
        OrganizationResponse organization
) {
}
