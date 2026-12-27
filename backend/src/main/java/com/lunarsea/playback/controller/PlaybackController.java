package com.lunarsea.playback.controller;

import com.lunarsea.common.api.ApiResponse;
import com.lunarsea.playback.dto.PlaybackResponse;
import com.lunarsea.playback.service.PlaybackService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

@RestController
@RequestMapping("/api/v1")
public class PlaybackController {

    private final PlaybackService playbackService;

    public PlaybackController(PlaybackService playbackService) {
        this.playbackService = playbackService;
    }

    @GetMapping("/works/{slug}/playback")
    public ApiResponse<PlaybackResponse> playback(@PathVariable String slug) {
        return ApiResponse.success(playbackService.getPlayback(slug));
    }

    @GetMapping("/playback/videos/{videoId}/stream")
    public ResponseEntity<StreamingResponseBody> stream(@PathVariable Long videoId, @RequestHeader HttpHeaders headers) {
        return playbackService.streamVideo(videoId, headers);
    }

    @GetMapping("/playback/videos/{videoId}/hls/{fileName}")
    public ResponseEntity<byte[]> hlsAsset(@PathVariable Long videoId, @PathVariable String fileName) {
        return playbackService.getHlsAsset(videoId, fileName);
    }

    @GetMapping("/playback/subtitles/{subtitleId}/vtt")
    public ResponseEntity<String> subtitle(@PathVariable Long subtitleId) {
        return playbackService.getSubtitle(subtitleId);
    }

    @GetMapping("/playback/work-cover/{slug}")
    public ResponseEntity<byte[]> workCover(@PathVariable String slug) {
        return playbackService.getWorkCover(slug);
    }

    @GetMapping("/playback/episodes/{slug}/{season}/{episode}/thumbnail")
    public ResponseEntity<byte[]> episodeThumbnail(
            @PathVariable String slug,
            @PathVariable int season,
            @PathVariable int episode
    ) {
        return playbackService.getEpisodeThumbnail(slug, season, episode);
    }
}
