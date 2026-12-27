package com.lunarsea.diary.dto;

import java.time.Instant;
import java.time.LocalDate;

public record DiaryEntryResponse(
        Long id,
        LocalDate entryDate,
        String title,
        String content,
        String sourceName,
        Instant createdAt
) {
}
