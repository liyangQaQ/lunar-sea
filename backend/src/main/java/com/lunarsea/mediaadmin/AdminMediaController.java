package com.lunarsea.mediaadmin;

import com.lunarsea.account.entity.User;
import com.lunarsea.account.security.AuthInterceptor;
import com.lunarsea.common.api.ApiResponse;
import com.lunarsea.mediaadmin.dto.AdminNovelResult;
import com.lunarsea.mediaadmin.dto.AdminVideoRequest;
import com.lunarsea.mediaadmin.dto.AdminVideoResult;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Administrator resource imports. All routes are protected by AuthInterceptor
 * (/api/v1/admin/**) and the service validates the persisted ADMIN role.
 */
@RestController
@RequestMapping("/api/v1/admin/media")
public class AdminMediaController {

    private final MediaAdminService mediaAdminService;

    public AdminMediaController(MediaAdminService mediaAdminService) {
        this.mediaAdminService = mediaAdminService;
    }

    @PostMapping(value = "/videos", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<AdminVideoResult>> addVideo(
            @RequestAttribute(name = AuthInterceptor.CURRENT_USER_ATTRIBUTE) User user,
            @RequestBody AdminVideoRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(mediaAdminService.addVideo(user, request)));
    }

    @PostMapping(value = "/novels", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<AdminNovelResult>> addNovel(
            @RequestAttribute(name = AuthInterceptor.CURRENT_USER_ATTRIBUTE) User user,
            @RequestPart("file") MultipartFile file
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(mediaAdminService.addNovel(user, file)));
    }
}
