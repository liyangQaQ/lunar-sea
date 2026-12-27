package com.lunarsea.playback.service;

import com.lunarsea.common.exception.ResourceNotFoundException;
import com.lunarsea.playback.config.MediaProperties;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Resolves database-stored media paths below the configured media root. The
 * API never accepts raw filesystem paths, and relative paths cannot escape
 * the root.
 */
@Component
public class MediaStorage {

    private final Path root;

    public MediaStorage(MediaProperties properties) {
        this.root = properties.root().toAbsolutePath().normalize();
    }

    public Path resolveExisting(String relativePath) {
        if (relativePath == null || relativePath.isBlank()) {
            throw new ResourceNotFoundException("媒体文件不存在");
        }
        Path relative;
        try {
            relative = Path.of(relativePath);
        } catch (RuntimeException exception) {
            throw new ResourceNotFoundException("媒体文件不存在");
        }
        if (relative.isAbsolute()) {
            throw new ResourceNotFoundException("媒体文件不存在");
        }
        Path resolved = root.resolve(relative).normalize();
        if (!resolved.startsWith(root) || !Files.isRegularFile(resolved)) {
            throw new ResourceNotFoundException("媒体文件不存在");
        }
        return resolved;
    }

    public String readUtf8(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new ResourceNotFoundException("媒体文件不存在");
        }
    }
}
