package com.lunarsea.reading.dto;

public record ReadingBookCardResponse(
        Long id,
        String slug,
        String title,
        String author,
        String category,
        String categoryLabel,
        String coverUrl,
        int chapterCount,
        int characterCount,
        int readingMinutes,
        String sourceFormat,
        boolean featured
) {
}
