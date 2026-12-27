package com.lunarsea.gallery.dto;

import java.time.Instant;
import java.util.List;

public record GalleryImageResponse(
        Long id,
        String slug,
        String title,
        String subtitle,
        String description,
        String imageUrl,
        String thumbnailUrl,
        String sourceFile,
        String sourceId,
        int sourcePage,
        int sourcePages,
        long fileSize,
        String fileFormat,
        int width,
        int height,
        String orientation,
        GalleryCategoryRef category,
        String author,
        String location,
        int year,
        List<String> palette,
        List<String> tags,
        boolean featured,
        Instant createdAt
) {
}
