package com.flowsuite.dto;

import com.flowsuite.entity.User;
import com.flowsuite.enums.Role;

import java.time.Instant;

public record UserResponse(
        Long id,
        String fullName,
        String email,
        Role role,
        Long organizationId,
        boolean active,
        Instant createdAt
) {
    public static UserResponse from(User user) {
        return new UserResponse(
                user.getId(),
                user.getFullName(),
                user.getEmail(),
                user.getRole(),
                user.getOrganization().getId(),
                user.isActive(),
                user.getCreatedAt()
        );
    }
}
