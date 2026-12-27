package com.lunarsea.common.api;

import java.time.Instant;

/**
 * Uniform response envelope for every public API endpoint.
 *
 * @param code      zero on success, HTTP status code on failure
 * @param message   short human-readable result
 * @param data      payload, {@code null} for failures
 * @param timestamp server time when the response was produced
 */
public record ApiResponse<T>(int code, String message, T data, Instant timestamp) {

    public static <T> ApiResponse<T> success(T data) {
        return new ApiResponse<>(0, "ok", data, Instant.now());
    }

    public static <T> ApiResponse<T> failure(int code, String message) {
        return new ApiResponse<>(code, message, null, Instant.now());
    }
}
