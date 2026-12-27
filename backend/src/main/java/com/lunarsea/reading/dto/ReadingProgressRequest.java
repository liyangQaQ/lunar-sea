package com.lunarsea.reading.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record ReadingProgressRequest(
        @NotNull(message = "章节编号不能为空")
        @Min(value = 1, message = "章节编号必须大于 0")
        Integer chapterNumber,

        @NotNull(message = "章节阅读位置不能为空")
        @DecimalMin(value = "0.0", message = "章节阅读位置不能小于 0")
        @DecimalMax(value = "1.0", message = "章节阅读位置不能大于 1")
        Double chapterProgress
) {
}
