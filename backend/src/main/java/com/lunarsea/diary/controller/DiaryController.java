package com.lunarsea.diary.controller;

import com.lunarsea.account.entity.User;
import com.lunarsea.account.security.AuthInterceptor;
import com.lunarsea.common.api.ApiResponse;
import com.lunarsea.common.api.PageResponse;
import com.lunarsea.diary.dto.DiaryEntryResponse;
import com.lunarsea.diary.dto.DiaryImportRequest;
import com.lunarsea.diary.dto.DiaryImportResponse;
import com.lunarsea.diary.service.DiaryService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/diary")
public class DiaryController {

    private final DiaryService diaryService;

    public DiaryController(DiaryService diaryService) {
        this.diaryService = diaryService;
    }

    @GetMapping
    public ApiResponse<PageResponse<DiaryEntryResponse>> list(
            @RequestAttribute(name = AuthInterceptor.CURRENT_USER_ATTRIBUTE) User user,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "30") int size
    ) {
        return ApiResponse.success(diaryService.list(user, page, size));
    }

    @PostMapping("/import")
    public ApiResponse<DiaryImportResponse> importEntries(
            @RequestAttribute(name = AuthInterceptor.CURRENT_USER_ATTRIBUTE) User user,
            @Valid @RequestBody DiaryImportRequest request
    ) {
        return ApiResponse.success(diaryService.importEntries(user, request));
    }
}
