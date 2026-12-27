package com.lunarsea.content.entity;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

public enum WorkStatus {

    COMPLETED("completed"),
    ONGOING("ongoing"),
    UPCOMING("upcoming");

    private final String slug;

    WorkStatus(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public String labelFor(WorkType type) {
        return switch (this) {
            case COMPLETED -> type == WorkType.MOVIE ? "已上映" : "已完结";
            case ONGOING -> switch (type) {
                case MOVIE -> "上映中";
                case TV -> "更新中";
                case ANIME -> "放送中";
                case NOVEL -> "连载中";
            };
            case UPCOMING -> switch (type) {
                case MOVIE -> "待映";
                case TV, ANIME -> "即将开播";
                case NOVEL -> "即将上线";
            };
        };
    }

    public static Optional<WorkStatus> fromSlug(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(values())
                .filter(status -> status.slug.equals(normalized))
                .findFirst();
    }
}
