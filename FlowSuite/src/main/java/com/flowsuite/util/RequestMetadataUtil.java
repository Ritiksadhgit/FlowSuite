package com.flowsuite.util;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Safely extracts non-sensitive HTTP request metadata (such as client IP) when executing inside a web request.
 */
public final class RequestMetadataUtil {

    private static final int MAX_IP_LENGTH = 64;

    private RequestMetadataUtil() {
    }

    public static String resolveClientIp() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (!(attributes instanceof ServletRequestAttributes servletAttributes)) {
            return null;
        }
        return resolveClientIp(servletAttributes.getRequest());
    }

    public static String resolveClientIp(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String forwardedFor = request.getHeader("X-Forwarded-For");
        String candidate = StringUtils.hasText(forwardedFor)
                ? forwardedFor.split(",")[0].trim()
                : request.getRemoteAddr();

        if (!StringUtils.hasText(candidate)) {
            return null;
        }
        String sanitized = candidate.replaceAll("[^0-9a-fA-F.:]", "");
        if (sanitized.isEmpty()) {
            return null;
        }
        return sanitized.length() > MAX_IP_LENGTH ? sanitized.substring(0, MAX_IP_LENGTH) : sanitized;
    }
}
