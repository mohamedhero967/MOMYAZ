package com.momyaz.common.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Map;

@Schema(description = "Standardized MOMYAZ API error envelope")
public record ApiError(
        @Schema(example = "2026-11-29T15:00:00Z")
        Instant timestamp,
        @Schema(example = "403")
        int status,
        @Schema(example = "FORBIDDEN")
        String code,
        @Schema(example = "You do not have access to this course")
        String message,
        @Schema(example = "/api/v1/courses/00000000-0000-0000-0000-000000000001")
        String path,
        @Schema(description = "Optional field-level validation errors")
        Map<String, String> details
) {
    public static ApiError of(int status, String code, String message, String path) {
        return new ApiError(Instant.now(), status, code, message, path, null);
    }

    public static ApiError of(int status, String code, String message, String path, Map<String, String> details) {
        return new ApiError(Instant.now(), status, code, message, path, details);
    }
}
