package com.lunarsea.playback.controller;

import com.lunarsea.account.entity.User;
import com.lunarsea.account.security.AuthInterceptor;
import com.lunarsea.common.api.ApiResponse;
import com.lunarsea.playback.dto.WatchProgressRequest;
import com.lunarsea.playback.dto.WatchProgressResponse;
import com.lunarsea.playback.service.PlaybackService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Per-user playback progress. The /api/v1/account/** prefix is protected by
 * AuthInterceptor, so every request has already resolved the current user.
 */
@RestController
@RequestMapping("/api/v1/account/progress")
public class PlaybackProgressController {

    private final PlaybackService playbackService;

    public PlaybackProgressController(PlaybackService playbackService) {
        this.playbackService = playbackService;
    }

    @GetMapping("/{episodeId}")
    public ApiResponse<WatchProgressResponse> getProgress(
            @RequestAttribute(name = AuthInterceptor.CURRENT_USER_ATTRIBUTE) User user,
            @PathVariable Long episodeId
    ) {
        return ApiResponse.success(playbackService.getProgress(user.getId(), episodeId));
    }

    @PutMapping("/{episodeId}")
    public ApiResponse<WatchProgressResponse> saveProgress(
            @RequestAttribute(name = AuthInterceptor.CURRENT_USER_ATTRIBUTE) User user,
            @PathVariable Long episodeId,
            @Valid @RequestBody WatchProgressRequest request
    ) {
        return ApiResponse.success(playbackService.saveProgress(user.getId(), episodeId, request));
    }
}
