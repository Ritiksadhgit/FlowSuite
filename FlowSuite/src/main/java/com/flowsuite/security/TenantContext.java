package com.flowsuite.security;

import com.flowsuite.enums.Role;
import com.flowsuite.exception.UnauthorizedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Resolves the authenticated user and tenant (organization) strictly from Spring SecurityContext.
 */
public final class TenantContext {

    private TenantContext() {
    }

    public static UserPrincipal getCurrentPrincipal() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new UnauthorizedException("Authentication is required");
        }
        if (!(authentication.getPrincipal() instanceof UserPrincipal principal)) {
            throw new UnauthorizedException("Invalid authentication principal");
        }
        return principal;
    }

    public static Long getCurrentOrganizationId() {
        return getCurrentPrincipal().getOrganizationId();
    }

    public static Long getCurrentUserId() {
        return getCurrentPrincipal().getUserId();
    }

    public static Role getCurrentRole() {
        return getCurrentPrincipal().getRole();
    }
}
