package com.momyaz.common.api;

import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Centralized pagination and sorting validator enforcing:
 * - page >= 0
 * - 1 <= size <= 100
 * - sortBy restricted to an allowlist of entity properties
 */
public final class PageRequestFactory {

    public static final int MAX_PAGE_SIZE = 100;

    private PageRequestFactory() {}

    public static Pageable of(int page, int size, Sort sort) {
        validateBounds(page, size);
        return PageRequest.of(page, size, sort);
    }

    public static Pageable of(int page, int size, String sortBy, String sortDirection, Set<String> allowedSortFields, String defaultSortField) {
        validateBounds(page, size);
        String field = (sortBy == null || sortBy.isBlank()) ? defaultSortField : sortBy.trim();
        if (!allowedSortFields.contains(field)) {
            throw ApiException.badRequest("Invalid sortBy field '" + field + "'. Allowed: " + allowedSortFields);
        }
        Sort.Direction dir;
        if (sortDirection == null || sortDirection.isBlank()) {
            dir = Sort.Direction.DESC;
        } else {
            try {
                dir = Sort.Direction.fromString(sortDirection.trim());
            } catch (IllegalArgumentException ex) {
                throw ApiException.badRequest("Invalid sortDirection '" + sortDirection + "'. Use ASC or DESC");
            }
        }
        return PageRequest.of(page, size, Sort.by(dir, field));
    }

    private static void validateBounds(int page, int size) {
        if (page < 0) {
            throw ApiException.badRequest("Query parameter 'page' must be >= 0");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw ApiException.badRequest("Query parameter 'size' must be between 1 and " + MAX_PAGE_SIZE);
        }
    }
}
