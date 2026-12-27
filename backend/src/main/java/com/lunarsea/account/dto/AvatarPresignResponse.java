package com.lunarsea.account.dto;

import java.time.Instant;

public record AvatarPresignResponse(
        boolean enabled,
        String uploadUrl,
        String objectKey,
        String publicUrl,
        String contentType,
        Instant expiresAt
) {
}
