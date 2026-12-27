package com.lunarsea.reading;

import java.util.Arrays;
import java.util.Optional;

/**
 * Curated shelf categories shared with the import script and the web client.
 */
public enum ReadingCategory {
    LITERATURE("literature", "文学"),
    SCIFI("scifi", "科幻"),
    SCIENCE("science", "科普"),
    FANTASY("fantasy", "幻想"),
    ROMANCE("romance", "言情"),
    LIGHTNOVEL("lightnovel", "轻小说"),
    HUMANITIES("humanities", "人文"),
    BUSINESS("business", "财经"),
    GROWTH("growth", "成长");

    private final String slug;
    private final String label;

    ReadingCategory(String slug, String label) {
        this.slug = slug;
        this.label = label;
    }

    public String slug() {
        return slug;
    }

    public String label() {
        return label;
    }

    public static Optional<ReadingCategory> fromSlug(String slug) {
        return Arrays.stream(values()).filter(category -> category.slug.equals(slug)).findFirst();
    }

    public static String labelOf(String slug) {
        return fromSlug(slug).map(ReadingCategory::label).orElse("其他");
    }
}
