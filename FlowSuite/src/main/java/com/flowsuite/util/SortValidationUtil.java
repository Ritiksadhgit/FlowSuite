package com.flowsuite.util;

import com.flowsuite.exception.BadRequestException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.Set;

/**
 * Validates Pageable sort properties against an explicit allowlist to prevent
 * invalid JPQL path errors and unauthorized nested-association sorting.
 */
public final class SortValidationUtil {

    private SortValidationUtil() {
    }

    public static void validateSort(Pageable pageable, Set<String> allowedFields) {
        if (pageable == null || pageable.getSort().isUnsorted()) {
            return;
        }
        for (Sort.Order order : pageable.getSort()) {
            if (!allowedFields.contains(order.getProperty())) {
                throw new BadRequestException("Unsupported sort field '" + order.getProperty() + "'");
            }
        }
    }
}
