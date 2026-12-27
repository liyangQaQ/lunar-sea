package com.lunarsea.playback.dto;

import java.time.Instant;

public record WatchProgressResponse(
        Long episodeId,
        int positionSeconds,
        int durationSeconds,
        Instant updatedAt
) {
}
