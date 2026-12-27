package com.lunarsea.account.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UpdateProfileRequest(
        @NotBlank(message = "请输入昵称")
        @Size(min = 2, max = 30, message = "昵称长度需在 2–30 个字符之间")
        String displayName,

        @NotBlank(message = "请输入用户名")
        @Pattern(regexp = "^[A-Za-z0-9_]{3,24}$", message = "用户名需为 3–24 位字母、数字或下划线")
        String username,

        @Size(max = 300, message = "个人简介不能超过 300 个字符")
        String bio,

        @Size(max = 1_500_000, message = "头像图片过大，请重新上传")
        String avatarUrl,

        @NotBlank(message = "请选择头像颜色")
        @Pattern(regexp = "^#[0-9a-fA-F]{6}$", message = "头像颜色格式不正确")
        String avatarColor
) {
}
