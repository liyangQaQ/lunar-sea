package com.lunarsea.account.security;

import com.lunarsea.account.entity.User;
import com.lunarsea.account.service.AccountService;
import com.lunarsea.common.exception.ForbiddenException;
import com.lunarsea.common.exception.UnauthorizedException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Resolves the bearer token used by the SPA and exposes the authenticated user
 * to protected controllers as request attributes.
 */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    public static final String CURRENT_USER_ATTRIBUTE = "lunarsea.auth.user";
    public static final String TOKEN_HASH_ATTRIBUTE = "lunarsea.auth.tokenHash";
    private static final String BEARER_PREFIX = "Bearer ";

    private final AccountService accountService;

    public AuthInterceptor(AccountService accountService) {
        this.accountService = accountService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            return true;
        }
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            throw new UnauthorizedException("请先登录");
        }
        String token = header.substring(BEARER_PREFIX.length()).trim();
        if (token.isEmpty()) {
            throw new UnauthorizedException("请先登录");
        }
        User user = accountService.authenticate(token);
        String path = request.getRequestURI();
        if (path != null && (path.startsWith("/api/v1/admin/") || path.startsWith("/api/v1/diary"))) {
            if (!user.isAdmin()) {
                throw new ForbiddenException(adminDeniedMessage(path));
            }
        }
        request.setAttribute(CURRENT_USER_ATTRIBUTE, user);
        request.setAttribute(TOKEN_HASH_ATTRIBUTE, accountService.hashToken(token));
        return true;
    }

    private static String adminDeniedMessage(String path) {
        if (path.startsWith("/api/v1/diary")) {
            return "日记仅限个人管理员账号使用";
        }
        if (path.startsWith("/api/v1/admin/gallery")) {
            return "只有管理员可以管理图库";
        }
        if (path.startsWith("/api/v1/admin/media")) {
            return "只有管理员可以管理资源";
        }
        return "只有管理员可以执行此操作";
    }
}
