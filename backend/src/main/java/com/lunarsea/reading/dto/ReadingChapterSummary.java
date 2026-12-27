package com.lunarsea.reading.dto;

public record ReadingChapterSummary(
        int chapterNumber,
        String title,
        int characterCount
) {
}
