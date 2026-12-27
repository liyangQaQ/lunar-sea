package com.lunarsea.reading.dto;

import java.time.Instant;

public record ReadingProgressResponse(
        String bookSlug,
        String bookTitle,
        String author,
        String coverUrl,
        int chapterNumber,
        String chapterTitle,
        double chapterProgress,
        double progressPercent,
        Instant updatedAt
) {
}
