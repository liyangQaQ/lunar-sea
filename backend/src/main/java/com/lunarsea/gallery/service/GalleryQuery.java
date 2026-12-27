package com.lunarsea.gallery.service;

public record GalleryQuery(
        String category,
        String orientation,
        String keyword,
        Boolean featured,
        int page,
        int size,
        String sort
) {
}
