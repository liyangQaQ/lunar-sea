package com.lunarsea.content.controller;

import com.lunarsea.common.api.ApiResponse;
import com.lunarsea.content.dto.CategoryResponse;
import com.lunarsea.content.dto.GenreResponse;
import com.lunarsea.content.service.ContentService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/meta")
public class TaxonomyController {

    private final ContentService contentService;

    public TaxonomyController(ContentService contentService) {
        this.contentService = contentService;
    }

    @GetMapping("/categories")
    public ApiResponse<List<CategoryResponse>> categories() {
        return ApiResponse.success(contentService.getCategories());
    }

    @GetMapping("/genres")
    public ApiResponse<List<GenreResponse>> genres(@RequestParam(required = false) String type) {
        return ApiResponse.success(contentService.getGenres(type));
    }
}
