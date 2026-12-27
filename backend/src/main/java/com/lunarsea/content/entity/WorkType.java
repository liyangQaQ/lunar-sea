package com.lunarsea.content.entity;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

public enum WorkType {

    MOVIE("movie", "电影", "FILM"),
    NOVEL("novel", "小说", "NOVEL"),
    ANIME("anime", "番剧", "ANIME"),
    TV("tv", "电视剧", "TV SERIES");

    private final String slug;
    private final String label;
    private final String englishLabel;

    WorkType(String slug, String label, String englishLabel) {
        this.slug = slug;
        this.label = label;
        this.englishLabel = englishLabel;
    }

    public String slug() {
        return slug;
    }

    public String label() {
        return label;
    }

    public String englishLabel() {
        return englishLabel;
    }

    public static Optional<WorkType> fromSlug(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(values())
                .filter(type -> type.slug.equals(normalized))
                .findFirst();
    }
}
