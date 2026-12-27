package com.lunarsea.gallery.controller;

import com.lunarsea.common.api.ApiResponse;
import com.lunarsea.common.api.PageResponse;
import com.lunarsea.gallery.dto.GalleryCategoryResponse;
import com.lunarsea.gallery.dto.GalleryImageResponse;
import com.lunarsea.gallery.service.GalleryQuery;
import com.lunarsea.gallery.service.GalleryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/gallery")
public class GalleryController {

    private final GalleryService galleryService;

    public GalleryController(GalleryService galleryService) {
        this.galleryService = galleryService;
    }

    @GetMapping
    public ApiResponse<PageResponse<GalleryImageResponse>> list(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String orientation,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Boolean featured,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "12") int size,
            @RequestParam(defaultValue = "curated") String sort
    ) {
        GalleryQuery query = new GalleryQuery(category, orientation, keyword, featured, page, size, sort);
        return ApiResponse.success(galleryService.search(query));
    }

    @GetMapping("/categories")
    public ApiResponse<List<GalleryCategoryResponse>> categories() {
        return ApiResponse.success(galleryService.getCategories());
    }

    @GetMapping("/{slug}")
    public ApiResponse<GalleryImageResponse> detail(@PathVariable String slug) {
        return ApiResponse.success(galleryService.getBySlug(slug));
    }
}
