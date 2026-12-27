package com.lunarsea.gallery.dto;

public record GalleryCategoryResponse(
        String slug,
        String label,
        String englishLabel,
        String description,
        String tone,
        String tint,
        long total
) {
}
