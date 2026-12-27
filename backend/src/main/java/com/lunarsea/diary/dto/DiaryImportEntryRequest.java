package com.lunarsea.diary.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record DiaryImportEntryRequest(
        @NotNull(message = "导入的日记缺少日期")
        LocalDate entryDate,

        @Size(max = 120, message = "日记标题不能超过 120 个字符")
        String title,

        @NotBlank(message = "日记内容不能为空")
        @Size(max = 200_000, message = "单篇日记内容不能超过 20 万个字符")
        String content,

        @Size(max = 255, message = "来源文件名不能超过 255 个字符")
        String sourceName
) {
}
