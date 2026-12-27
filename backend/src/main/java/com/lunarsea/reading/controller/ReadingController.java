package com.lunarsea.reading.controller;

import com.lunarsea.common.api.ApiResponse;
import com.lunarsea.reading.dto.ReadingBookDetailResponse;
import com.lunarsea.reading.dto.ReadingCatalogResponse;
import com.lunarsea.reading.dto.ReadingChapterResponse;
import com.lunarsea.reading.service.ReadingService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/reading")
public class ReadingController {

    private final ReadingService readingService;

    public ReadingController(ReadingService readingService) {
        this.readingService = readingService;
    }

    @GetMapping("/books")
    public ApiResponse<ReadingCatalogResponse> catalog(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String sort
    ) {
        return ApiResponse.success(readingService.getCatalog(q, category, sort));
    }

    @GetMapping("/books/{slug}")
    public ApiResponse<ReadingBookDetailResponse> book(@PathVariable String slug) {
        return ApiResponse.success(readingService.getBook(slug));
    }

    @GetMapping("/books/{slug}/chapters/{chapterNumber}")
    public ApiResponse<ReadingChapterResponse> chapter(
            @PathVariable String slug,
            @PathVariable int chapterNumber
    ) {
        return ApiResponse.success(readingService.getChapter(slug, chapterNumber));
    }

    @GetMapping("/books/{slug}/cover")
    public ResponseEntity<byte[]> cover(@PathVariable String slug) {
        return readingService.getCover(slug);
    }

    @GetMapping("/books/{slug}/images/{fileName}")
    public ResponseEntity<byte[]> illustration(
            @PathVariable String slug,
            @PathVariable String fileName
    ) {
        return readingService.getIllustration(slug, fileName);
    }
}
