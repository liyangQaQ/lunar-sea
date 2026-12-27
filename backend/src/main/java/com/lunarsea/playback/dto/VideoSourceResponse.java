package com.lunarsea.playback.dto;

public record VideoSourceResponse(
        Long id,
        String label,
        Integer width,
        Integer height,
        String videoCodec,
        String audioCodec,
        boolean defaultSource,
        String mimeType,
        String streamUrl
) {
}
