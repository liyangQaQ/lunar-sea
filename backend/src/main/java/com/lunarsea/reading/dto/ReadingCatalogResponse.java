package com.lunarsea.reading.dto;

import java.util.List;

public record ReadingCatalogResponse(
        List<ReadingBookCardResponse> books,
        int total,
        List<ReadingCategoryResponse> categories
) {
}
