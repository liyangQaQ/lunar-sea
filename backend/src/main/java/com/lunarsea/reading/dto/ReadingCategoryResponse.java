package com.lunarsea.reading.dto;

public record ReadingCategoryResponse(
        String slug,
        String label,
        long count
) {
}
