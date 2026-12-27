package com.lunarsea.diary.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record DiaryImportRequest(
        @NotEmpty(message = "没有可导入的日记")
        @Size(max = 500, message = "一次最多导入 500 篇日记")
        List<@NotNull(message = "日记条目不能为空") @Valid DiaryImportEntryRequest> entries
) {
}
