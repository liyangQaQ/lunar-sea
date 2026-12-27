package com.lunarsea.gallery.controller;

import com.lunarsea.account.entity.User;
import com.lunarsea.account.security.AuthInterceptor;
import com.lunarsea.common.api.ApiResponse;
import com.lunarsea.gallery.dto.GalleryImageResponse;
import com.lunarsea.gallery.service.GalleryAdminService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Admin-only gallery management. All routes are behind AuthInterceptor and the
 * service verifies the persisted ADMIN role. Public read endpoints remain on
 * /api/v1/gallery.
 */
@RestController
@RequestMapping("/api/v1/admin/gallery")
public class GalleryAdminController {

    private final GalleryAdminService adminService;

    public GalleryAdminController(GalleryAdminService adminService) {
        this.adminService = adminService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<GalleryImageResponse>> upload(
            @RequestAttribute(name = AuthInterceptor.CURRENT_USER_ATTRIBUTE) User user,
            @RequestPart("file") MultipartFile file,
            @RequestParam(value = "title", required = false) String title
    ) {
        GalleryImageResponse created = adminService.upload(user, file, title);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(created));
    }

    @DeleteMapping("/{slug}")
    public ApiResponse<Void> delete(
            @RequestAttribute(name = AuthInterceptor.CURRENT_USER_ATTRIBUTE) User user,
            @PathVariable String slug
    ) {
        adminService.delete(user, slug);
        return ApiResponse.success(null);
    }
}
