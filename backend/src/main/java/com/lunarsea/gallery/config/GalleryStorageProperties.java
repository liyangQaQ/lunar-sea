package com.lunarsea.gallery.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;

/**
 * Local folders used by admin gallery management.
 *
 * <p>sourceDir is the original picture folder (kept in sync with the Python
 * importer), publicDir is the served gallery asset folder
 * ({@code frontend/public/gallery}), and trashDir receives originals moved out
 * by an administrator instead of being permanently erased.</p>
 */
@ConfigurationProperties(prefix = "app.gallery")
public record GalleryStorageProperties(Path sourceDir, Path publicDir, Path trashDir) {
}
