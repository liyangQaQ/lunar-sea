package com.lunarsea.account.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

public record AvatarPresignRequest(
        @NotBlank(message = "缺少图片类型")
        String contentType,

        @Min(value = 1, message = "头像文件不能为空")
        @Max(value = 5 * 1024 * 1024, message = "头像图片不能超过 5MB")
        long fileSize
) {
}
