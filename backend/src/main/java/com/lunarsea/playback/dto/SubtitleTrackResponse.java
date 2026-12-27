package com.lunarsea.playback.dto;

public record SubtitleTrackResponse(
        Long id,
        String label,
        String language,
        boolean defaultTrack
) {
}
