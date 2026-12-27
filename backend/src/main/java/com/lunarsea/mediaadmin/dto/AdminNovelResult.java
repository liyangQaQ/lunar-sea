package com.lunarsea.mediaadmin.dto;

public record AdminNovelResult(
        String slug,
        String title,
        String author,
        int chapterCount,
        int characterCount,
        int readingMinutes,
        String sourceFormat
) {
}
