package com.lunarsea.content.service;

/**
 * Normalized query parameters for the work catalog.
 */
public record WorkQuery(
        String type,
        String genre,
        Integer year,
        String keyword,
        String status,
        Boolean featured,
        int page,
        int size,
        String sort,
        String excludeType
) {
    public WorkQuery(
            String type,
            String genre,
            Integer year,
            String keyword,
            String status,
            Boolean featured,
            int page,
            int size,
            String sort
    ) {
        this(type, genre, year, keyword, status, featured, page, size, sort, null);
    }
}
