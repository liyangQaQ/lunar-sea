package com.lunarsea.account.dto;

import java.time.Instant;
import java.util.Map;

public record UserResponse(
        Long id,
        String email,
        String username,
        String displayName,
        String bio,
        String avatarUrl,
        String avatarColor,
        Map<String, Object> preferences,
        String role,
        Instant createdAt
) {
}
