package com.lunarsea.account.controller;

import com.lunarsea.account.dto.AuthResponse;
import com.lunarsea.account.dto.LoginRequest;
import com.lunarsea.account.dto.RegisterRequest;
import com.lunarsea.account.dto.UserResponse;
import com.lunarsea.account.entity.User;
import com.lunarsea.account.security.AuthInterceptor;
import com.lunarsea.account.security.AuthRateLimiter;
import com.lunarsea.account.service.AccountService;
import com.lunarsea.common.api.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AccountService accountService;
    private final AuthRateLimiter rateLimiter;

    public AuthController(AccountService accountService, AuthRateLimiter rateLimiter) {
        this.accountService = accountService;
        this.rateLimiter = rateLimiter;
    }

    @PostMapping("/register")
    public ApiResponse<AuthResponse> register(
            @Valid @RequestBody RegisterRequest request,
            HttpServletRequest servletRequest
    ) {
        rateLimiter.check("register", servletRequest);
        return ApiResponse.success(accountService.register(request));
    }

    @PostMapping("/login")
    public ApiResponse<AuthResponse> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest servletRequest
    ) {
        rateLimiter.check("login", servletRequest);
        return ApiResponse.success(accountService.login(request));
    }

    @GetMapping("/me")
    public ApiResponse<UserResponse> me(
            @RequestAttribute(name = AuthInterceptor.CURRENT_USER_ATTRIBUTE) User user
    ) {
        return ApiResponse.success(accountService.toResponse(user));
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(
            @RequestAttribute(name = AuthInterceptor.TOKEN_HASH_ATTRIBUTE) String tokenHash
    ) {
        accountService.logout(tokenHash);
        return ApiResponse.success(null);
    }
}
