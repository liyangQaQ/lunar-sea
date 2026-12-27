package com.lunarsea.content.controller;

import com.lunarsea.common.api.ApiResponse;
import com.lunarsea.content.dto.HomeResponse;
import com.lunarsea.content.service.ContentService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/home")
public class HomeController {

    private final ContentService contentService;

    public HomeController(ContentService contentService) {
        this.contentService = contentService;
    }

    @GetMapping
    public ApiResponse<HomeResponse> home(
            @RequestParam(defaultValue = "6") int limit
    ) {
        return ApiResponse.success(contentService.getHome(limit));
    }
}
