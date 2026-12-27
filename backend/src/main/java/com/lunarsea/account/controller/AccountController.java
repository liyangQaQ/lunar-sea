package com.lunarsea.account.controller;

import com.lunarsea.account.dto.AvatarPresignRequest;
import com.lunarsea.account.dto.AvatarPresignResponse;
import com.lunarsea.account.dto.ChangePasswordRequest;
import com.lunarsea.account.dto.PreferencesRequest;
import com.lunarsea.account.dto.UpdateAvatarRequest;
import com.lunarsea.account.dto.UpdateProfileRequest;
import com.lunarsea.account.dto.UserResponse;
import com.lunarsea.account.entity.User;
import com.lunarsea.account.security.AuthInterceptor;
import com.lunarsea.account.security.AuthRateLimiter;
import com.lunarsea.account.service.AccountService;
import com.lunarsea.common.api.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/account")
public class AccountController {

    private final AccountService accountService;
    private final AuthRateLimiter rateLimiter;

    public AccountController(AccountService accountService, AuthRateLimiter rateLimiter) {
        this.accountService = accountService;
        this.rateLimiter = rateLimiter;
    }

    @PutMapping("/profile")
    public ApiResponse<UserResponse> updateProfile(
            @RequestAttribute(name = AuthInterceptor.CURRENT_USER_ATTRIBUTE) User user,
            @Valid @RequestBody UpdateProfileRequest request
    ) {
        return ApiResponse.success(accountService.updateProfile(user.getId(), request));
    }

    @PostMapping("/avatar/presign")
    public ApiResponse<AvatarPresignResponse> presignAvatar(
            @RequestAttribute(name = AuthInterceptor.CURRENT_USER_ATTRIBUTE) User user,
            @Valid @RequestBody AvatarPresignRequest request
    ) {
        return ApiResponse.success(accountService.presignAvatarUpload(user.getId(), request));
    }

    @PutMapping("/avatar")
    public ApiResponse<UserResponse> updateAvatar(
            @RequestAttribute(name = AuthInterceptor.CURRENT_USER_ATTRIBUTE) User user,
            @Valid @RequestBody UpdateAvatarRequest request
    ) {
        return ApiResponse.success(accountService.updateAvatar(user.getId(), request));
    }

    @PutMapping("/preferences")
    public ApiResponse<UserResponse> updatePreferences(
            @RequestAttribute(name = AuthInterceptor.CURRENT_USER_ATTRIBUTE) User user,
            @Valid @RequestBody PreferencesRequest request
    ) {
        return ApiResponse.success(accountService.updatePreferences(user.getId(), request.preferences()));
    }

    @PostMapping("/password")
    public ApiResponse<Void> changePassword(
            @RequestAttribute(name = AuthInterceptor.CURRENT_USER_ATTRIBUTE) User user,
            @RequestAttribute(name = AuthInterceptor.TOKEN_HASH_ATTRIBUTE) String tokenHash,
            @Valid @RequestBody ChangePasswordRequest request,
            HttpServletRequest servletRequest
    ) {
        rateLimiter.check("password", servletRequest);
        accountService.changePassword(user.getId(), tokenHash, request);
        return ApiResponse.success(null);
    }
}
