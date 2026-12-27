package com.lunarsea.reading.dto;

public record ReadingChapterResponse(
        Long bookId,
        String bookSlug,
        String bookTitle,
        String author,
        int chapterNumber,
        String chapterTitle,
        String contentHtml,
        int characterCount,
        int totalChapters,
        Integer previousChapter,
        Integer nextChapter
) {
}
