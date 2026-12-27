package com.lunarsea.account.dto;

import jakarta.validation.constraints.NotNull;

import java.util.Map;

public record PreferencesRequest(
        @NotNull(message = "偏好设置不能为空")
        Map<String, Object> preferences
) {
}
