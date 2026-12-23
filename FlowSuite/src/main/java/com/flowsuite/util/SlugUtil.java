package com.flowsuite.util;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Generates clean URL-safe slugs from organization names.
 */
public final class SlugUtil {

    private SlugUtil() {
    }

    public static String toSlug(String input) {
        if (input == null || input.isBlank()) {
            return "workspace";
        }
        String normalized = Normalizer.normalize(input, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");

        if (normalized.isEmpty()) {
            return "workspace";
        }
        return normalized.length() > 120 ? normalized.substring(0, 120).replaceAll("-+$", "") : normalized;
    }
}
