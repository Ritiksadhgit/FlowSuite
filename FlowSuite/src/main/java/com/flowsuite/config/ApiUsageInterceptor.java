package com.flowsuite.config;

import com.flowsuite.security.UserPrincipal;
import com.flowsuite.service.UsageTrackingService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.List;

/**
 * Tracks monthly API request usage per authenticated tenant and enforces monthly API quotas
 * while allowing billing, usage inspection, and auth endpoints to remain reachable.
 */
@Component
@RequiredArgsConstructor
public class ApiUsageInterceptor implements HandlerInterceptor {

    private static final List<String> QUOTA_EXEMPT_PREFIXES = List.of(
            "/api/v1/billing",
            "/api/v1/usage",
            "/api/v1/auth",
            "/api/v1/health"
    );

    private final UsageTrackingService usageTrackingService;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return true;
        }
        if (!(authentication.getPrincipal() instanceof UserPrincipal principal)) {
            return true;
        }

        String uri = request.getRequestURI();
        boolean enforceQuota = QUOTA_EXEMPT_PREFIXES.stream().noneMatch(uri::startsWith);
        usageTrackingService.trackAndCheckQuota(principal.getOrganizationId(), enforceQuota);
        return true;
    }
}
