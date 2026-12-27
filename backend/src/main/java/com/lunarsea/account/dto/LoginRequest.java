package com.lunarsea.account.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @NotBlank(message = "请输入邮箱或用户名")
        @Size(max = 254, message = "账号过长")
        String identifier,

        @NotBlank(message = "请输入密码")
        @Size(max = 128, message = "邮箱、用户名或密码不正确")
        String password,

        boolean rememberMe
) {
}
