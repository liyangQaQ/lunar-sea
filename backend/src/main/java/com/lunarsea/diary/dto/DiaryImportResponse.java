package com.lunarsea.diary.dto;

public record DiaryImportResponse(int imported, int skipped, int total) {
}
