package com.lunarsea.content.controller;

import com.lunarsea.common.api.ApiResponse;
import com.lunarsea.common.api.PageResponse;
import com.lunarsea.content.dto.WorkCardResponse;
import com.lunarsea.content.dto.WorkDetailResponse;
import com.lunarsea.content.service.ContentService;
import com.lunarsea.content.service.WorkQuery;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/works")
public class WorkController {

    private final ContentService contentService;

    public WorkController(ContentService contentService) {
        this.contentService = contentService;
    }

    /**
     * Filterable catalog used by the library page.
     *
     * Supported sort values: latest, rating, year, title.
     */
    @GetMapping
    public ApiResponse<PageResponse<WorkCardResponse>> list(
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String genre,
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Boolean featured,
            @RequestParam(required = false) String excludeType,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "12") int size,
            @RequestParam(defaultValue = "latest") String sort
    ) {
        WorkQuery query = new WorkQuery(
                type, genre, year, keyword, status, featured, page, size, sort, excludeType
        );
        return ApiResponse.success(contentService.search(query));
    }

    @GetMapping("/{slug}")
    public ApiResponse<WorkDetailResponse> detail(@PathVariable String slug) {
        return ApiResponse.success(contentService.getBySlug(slug));
    }

    @GetMapping("/{slug}/related")
    public ApiResponse<List<WorkCardResponse>> related(
            @PathVariable String slug,
            @RequestParam(defaultValue = "4") int limit
    ) {
        return ApiResponse.success(contentService.getRelated(slug, limit));
    }
}
