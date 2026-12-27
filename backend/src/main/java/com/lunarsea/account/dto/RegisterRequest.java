package com.lunarsea.account.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank(message = "请输入邮箱")
        @Email(message = "邮箱格式不正确")
        @Size(max = 254, message = "邮箱过长")
        String email,

        @NotBlank(message = "请输入用户名")
        @Pattern(regexp = "^[A-Za-z0-9_]{3,24}$", message = "用户名需为 3–24 位字母、数字或下划线")
        String username,

        @NotBlank(message = "请输入昵称")
        @Size(min = 2, max = 30, message = "昵称长度需在 2–30 个字符之间")
        String displayName,

        @NotBlank(message = "请输入密码")
        @Size(min = 8, max = 72, message = "密码长度需在 8–72 位之间")
        String password
) {
}
