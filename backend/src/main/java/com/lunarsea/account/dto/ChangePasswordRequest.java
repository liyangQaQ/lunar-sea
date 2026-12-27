package com.lunarsea.account.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChangePasswordRequest(
        @NotBlank(message = "请输入当前密码")
        @Size(max = 128, message = "当前密码不正确")
        String currentPassword,

        @NotBlank(message = "请输入新密码")
        @Size(min = 8, max = 72, message = "新密码长度需在 8–72 位之间")
        String newPassword
) {
}
