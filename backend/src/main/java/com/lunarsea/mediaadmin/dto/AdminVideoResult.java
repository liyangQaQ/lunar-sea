package com.lunarsea.mediaadmin.dto;

import java.util.List;

public record AdminVideoResult(
        String slug,
        String title,
        String type,
        int episodeCount,
        int videoCount,
        int subtitleCount,
        List<String> warnings
) {
}
