package com.lunarsea.playback.dto;

import com.lunarsea.content.dto.WorkDetailResponse;

import java.util.List;

public record PlaybackResponse(WorkDetailResponse work, List<EpisodeResponse> episodes) {
}
