package com.lunarsea.mediaadmin.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Request body for POST /api/v1/admin/media/videos. sourcePath is a local file
 * (single movie) or a local folder (TV series / anime) on the server machine.
 */
public record AdminVideoRequest(
        String type,
        String title,
        String originalTitle,
        String tagline,
        String summary,
        String slug,
        Integer releaseYear,
        String region,
        String creator,
        String status,
        BigDecimal rating,
        List<String> genres,
        Map<String, Object> metadata,
        String sourcePath
) {
}
