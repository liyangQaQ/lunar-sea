package com.lunarsea.playback.dto;

import java.time.LocalDate;
import java.util.List;

public record EpisodeResponse(
        Long id,
        int seasonNumber,
        int episodeNumber,
        String title,
        String synopsis,
        Integer durationSeconds,
        String thumbnailUrl,
        LocalDate airDate,
        List<VideoSourceResponse> videos,
        List<SubtitleTrackResponse> subtitles
) {
}
