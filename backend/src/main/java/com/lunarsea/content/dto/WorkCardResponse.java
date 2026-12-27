package com.lunarsea.content.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record WorkCardResponse(
        Long id,
        String slug,
        String type,
        String typeLabel,
        String title,
        String originalTitle,
        String tagline,
        String summary,
        String coverUrl,
        Integer releaseYear,
        String status,
        String statusLabel,
        BigDecimal rating,
        int ratingCount,
        String creator,
        String region,
        List<GenreResponse> genres,
        boolean featured,
        Instant createdAt
) {
}
