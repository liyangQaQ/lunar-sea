package com.lunarsea.reading.dto;

import java.util.List;

public record ReadingBookDetailResponse(
        Long id,
        String slug,
        String title,
        String author,
        String description,
        String category,
        String categoryLabel,
        String coverUrl,
        String language,
        String publisher,
        Integer publishedYear,
        String sourceFormat,
        int chapterCount,
        int characterCount,
        int readingMinutes,
        boolean featured,
        List<ReadingChapterSummary> chapters
) {
}
