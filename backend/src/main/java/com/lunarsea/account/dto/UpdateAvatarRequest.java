package com.lunarsea.account.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UpdateAvatarRequest(
        @Size(max = 1_500_000, message = "头像图片过大，请重新上传")
        String avatarUrl,

        @Size(max = 500, message = "头像路径格式不正确")
        String avatarKey,

        @NotBlank(message = "请选择头像颜色")
        @Pattern(regexp = "^#[0-9a-fA-F]{6}$", message = "头像颜色格式不正确")
        String avatarColor
) {
    public UpdateAvatarRequest(String avatarUrl, String avatarColor) {
        this(avatarUrl, null, avatarColor);
    }
}
