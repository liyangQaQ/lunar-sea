package com.lunarsea.playback.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;

@ConfigurationProperties(prefix = "app.media")
public record MediaProperties(Path root) {

    public MediaProperties {
        if (root == null) {
            throw new IllegalArgumentException("app.media.root must be configured");
        }
    }
}
