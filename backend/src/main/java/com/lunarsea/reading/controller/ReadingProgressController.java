package com.lunarsea.reading.controller;

import com.lunarsea.account.entity.User;
import com.lunarsea.account.security.AuthInterceptor;
import com.lunarsea.common.api.ApiResponse;
import com.lunarsea.reading.dto.ReadingProgressRequest;
import com.lunarsea.reading.dto.ReadingProgressResponse;
import com.lunarsea.reading.service.ReadingService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Per-user reading progress. The /api/v1/account/** prefix is protected by
 * AuthInterceptor, so every request has already resolved the current user.
 */
@RestController
@RequestMapping("/api/v1/account/reading/progress")
public class ReadingProgressController {

    private final ReadingService readingService;

    public ReadingProgressController(ReadingService readingService) {
        this.readingService = readingService;
    }

    @GetMapping
    public ApiResponse<List<ReadingProgressResponse>> list(
            @RequestAttribute(name = AuthInterceptor.CURRENT_USER_ATTRIBUTE) User user
    ) {
        return ApiResponse.success(readingService.getProgressList(user.getId()));
    }

    @GetMapping("/{slug}")
    public ApiResponse<ReadingProgressResponse> get(
            @RequestAttribute(name = AuthInterceptor.CURRENT_USER_ATTRIBUTE) User user,
            @PathVariable String slug
    ) {
        return ApiResponse.success(readingService.getProgress(user.getId(), slug));
    }

    @PutMapping("/{slug}")
    public ApiResponse<ReadingProgressResponse> save(
            @RequestAttribute(name = AuthInterceptor.CURRENT_USER_ATTRIBUTE) User user,
            @PathVariable String slug,
            @Valid @RequestBody ReadingProgressRequest request
    ) {
        return ApiResponse.success(readingService.saveProgress(user.getId(), slug, request));
    }
}
