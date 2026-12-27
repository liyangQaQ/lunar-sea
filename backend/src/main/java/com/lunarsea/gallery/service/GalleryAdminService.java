package com.lunarsea.gallery.service;

import com.lunarsea.account.entity.User;
import com.lunarsea.common.exception.BadRequestException;
import com.lunarsea.common.exception.ForbiddenException;
import com.lunarsea.common.exception.PayloadTooLargeException;
import com.lunarsea.common.exception.ResourceNotFoundException;
import com.lunarsea.common.storage.ObjectStorageService;
import com.lunarsea.gallery.config.GalleryStorageProperties;
import com.lunarsea.gallery.dto.GalleryImageResponse;
import com.lunarsea.gallery.entity.GalleryCategory;
import com.lunarsea.gallery.entity.GalleryImage;
import com.lunarsea.gallery.repository.GalleryCategoryRepository;
import com.lunarsea.gallery.repository.GalleryImageRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Admin-only gallery management: upload a picture directly into the gallery or
 * delete a picture from it.
 *
 * <p>The original upload is written to {@code app.gallery.source-dir}; display
 * and thumbnail JPEG derivatives are written to {@code app.gallery.public-dir}
 * and {@code .../thumbs}. Deleting removes the database row and derivatives and
 * moves the original into {@code app.gallery.trash-dir} so it can be restored
 * manually. Only accounts whose persisted role is ADMIN may call these methods;
 * controllers also protect the routes.</p>
 */
@Service
@Transactional(readOnly = true)
public class GalleryAdminService {

    private static final Logger log = LoggerFactory.getLogger(GalleryAdminService.class);
    private static final Pattern NAME_RE = Pattern.compile("^(.*)_(\\d{5,})(?:_p(\\d+))?$");
    private static final Pattern DIGITS_ONLY = Pattern.compile("\\d{10,}");
    private static final Pattern HEX_NAME = Pattern.compile("[0-9a-fA-F]{20,}(?:_raw)?");
    private static final int MAX_ORIGINAL_NAME_LENGTH = 180;
    private static final int MAX_TITLE_LENGTH = 200;

    private final GalleryImageRepository imageRepository;
    private final GalleryCategoryRepository categoryRepository;
    private final GalleryService galleryService;
    private final GalleryImageProcessor imageProcessor;
    private final GalleryStorageProperties storage;
    private final ObjectStorageService objectStorageService;

    public GalleryAdminService(
            GalleryImageRepository imageRepository,
            GalleryCategoryRepository categoryRepository,
            GalleryService galleryService,
            GalleryImageProcessor imageProcessor,
            GalleryStorageProperties storage,
            ObjectStorageService objectStorageService
    ) {
        this.imageRepository = imageRepository;
        this.categoryRepository = categoryRepository;
        this.galleryService = galleryService;
        this.imageProcessor = imageProcessor;
        this.storage = storage;
        this.objectStorageService = objectStorageService;
    }

    @Transactional
    public GalleryImageResponse upload(User actor, MultipartFile file, String requestedTitle) {
        requireAdmin(actor);
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("请选择要添加的图片");
        }
        if (file.getSize() > 40L * 1024 * 1024) {
            throw new PayloadTooLargeException("单张图片不能超过 40MB");
        }
        byte[] originalBytes;
        try {
            originalBytes = file.getBytes();
        } catch (IOException exception) {
            throw new IllegalStateException("无法读取上传的图片", exception);
        }
        if (originalBytes.length == 0) {
            throw new BadRequestException("请选择要添加的图片");
        }
        if (originalBytes.length > 40L * 1024 * 1024) {
            throw new PayloadTooLargeException("单张图片不能超过 40MB");
        }

        String originalName = sanitizeFilename(file.getOriginalFilename());
        String stem = stripExtension(originalName);
        Matcher matcher = NAME_RE.matcher(stem);
        boolean hasId = matcher.matches();
        String prefix = hasId ? matcher.group(1) : stem;
        String sourceId = hasId && matcher.group(2).length() <= 32 ? matcher.group(2) : null;

        String title = requestedTitle == null ? "" : requestedTitle.trim();
        if (title.length() > MAX_TITLE_LENGTH) {
            throw new BadRequestException("标题不能超过 200 个字符");
        }
        if (title.isEmpty()) {
            title = humanTitle(stem, prefix, hasId);
        }
        title = truncate(title, MAX_TITLE_LENGTH);

        GalleryImageProcessor.ProcessedImage processed = imageProcessor.process(originalBytes);
        String slug = nextSlug();

        String format = processed.format();
        String formatLabel = formatLabel(format);
        String orientationLabel = switch (orientation(processed.width(), processed.height())) {
            case "landscape" -> "横幅";
            case "square" -> "方图";
            default -> "竖幅";
        };
        List<String> tags = new ArrayList<>();
        tags.add(orientationLabel);
        tags.add(formatLabel);
        if (processed.animated()) {
            tags.add("动图");
        }
        if (Math.max(processed.width(), processed.height()) >= 4000) {
            tags.add("高清");
        }

        GalleryCategory category = categoryRepository.findBySlug(processed.category())
                .orElseThrow(() -> new IllegalStateException("Missing gallery category: " + processed.category()));
        int sortOrder = imageRepository.findMinSortOrder() - 1;
        Instant now = Instant.now();
        List<Path> createdFiles = new ArrayList<>();
        List<String> uploadedKeys = new ArrayList<>();
        boolean success = false;
        try {
            String storedName;
            String imageKey = "gallery/" + slug + ".jpg";
            String thumbnailKey = "gallery/thumbs/" + slug + ".jpg";
            String originalKey;

            if (objectStorageService.isCloudEnabled()) {
                storedName = cloudSourceName(originalName, slug);
                originalKey = "gallery/originals/" + storedName;

                objectStorageService.putObject(
                        originalKey, originalBytes, contentTypeForFormat(format), "private, max-age=31536000");
                uploadedKeys.add(originalKey);
                objectStorageService.putObject(
                        imageKey, processed.displayJpeg(), "image/jpeg", "public, max-age=31536000, immutable");
                uploadedKeys.add(imageKey);
                objectStorageService.putObject(
                        thumbnailKey, processed.thumbnailJpeg(), "image/jpeg", "public, max-age=31536000, immutable");
                uploadedKeys.add(thumbnailKey);
            } else {
                Path sourceRoot = sourceRoot();
                Path publicRoot = publicRoot();
                Files.createDirectories(sourceRoot);
                storedName = uniqueSourceName(sourceRoot, originalName, slug);
                originalKey = "gallery/originals/" + storedName;
                Path originalPath = sourceRoot.resolve(storedName);
                Files.write(originalPath, originalBytes, StandardOpenOption.CREATE_NEW);
                createdFiles.add(originalPath);

                Path displayPath = publicRoot.resolve(slug + ".jpg");
                Path thumbnailPath = publicRoot.resolve("thumbs").resolve(slug + ".jpg");
                Files.createDirectories(displayPath.getParent());
                Files.createDirectories(thumbnailPath.getParent());
                Files.write(displayPath, processed.displayJpeg(), StandardOpenOption.CREATE_NEW);
                createdFiles.add(displayPath);
                Files.write(thumbnailPath, processed.thumbnailJpeg(), StandardOpenOption.CREATE_NEW);
                createdFiles.add(thumbnailPath);
            }

            String subtitle = sourceId != null
                    ? "SHAFT · No. " + sourceId
                    : "SHAFT · 管理员上传";
            String description = "本地图库 shaft 收藏的原图，" + formatLabel + " 格式，"
                    + sizeText(originalBytes.length) + "，" + processed.width() + " × " + processed.height()
                    + " 像素。由管理员上传。原文件名：" + storedName + "。";
            GalleryImage image = new GalleryImage(
                    slug,
                    title,
                    subtitle,
                    description,
                    "/gallery/" + slug + ".jpg",
                    "/gallery/thumbs/" + slug + ".jpg",
                    storedName,
                    sourceId,
                    1,
                    1,
                    originalBytes.length,
                    format,
                    processed.width(),
                    processed.height(),
                    category,
                    "未署名",
                    "shaft",
                    ZonedDateTime.now().getYear(),
                    processed.palette(),
                    tags,
                    false,
                    sortOrder,
                    now
            );
            image.setImageKey(imageKey);
            image.setThumbnailKey(thumbnailKey);
            image.setOriginalKey(originalKey);
            imageRepository.saveAndFlush(image);
            GalleryImageResponse response = galleryService.getBySlug(slug);
            success = true;
            return response;
        } catch (IOException exception) {
            throw new IllegalStateException("无法写入图库文件，请检查存储目录", exception);
        } finally {
            if (!success) {
                for (String key : uploadedKeys) {
                    try {
                        objectStorageService.deleteObject(key);
                    } catch (RuntimeException cleanup) {
                        log.warn("Unable to clean up uploaded COS gallery object {}", key, cleanup);
                    }
                }
                for (Path path : createdFiles) {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException cleanup) {
                        log.warn("Unable to clean up uploaded gallery file {}", path, cleanup);
                    }
                }
            }
        }
    }

    @Transactional
    public void delete(User actor, String rawSlug) {
        requireAdmin(actor);
        if (rawSlug == null || rawSlug.isBlank()) {
            throw new ResourceNotFoundException("没有找到这幅作品");
        }
        String slug = rawSlug.trim();
        GalleryImage image = imageRepository.findBySlug(slug)
                .orElseThrow(() -> new ResourceNotFoundException("没有找到这幅作品"));
        String title = image.getTitle();
        imageRepository.delete(image);
        imageRepository.flush();

        if (objectStorageService.isCloudEnabled()) {
            objectStorageService.deleteObject(image.getThumbnailKey());
            objectStorageService.deleteObject(image.getImageKey());
            objectStorageService.deleteObject(image.getOriginalKey());
            log.info("Admin {} deleted gallery picture {} ({}) from cloud object storage",
                    actor.getUsername(), slug, title);
        } else {
            deleteLocalAsset(image.getThumbnailUrl());
            deleteLocalAsset(image.getImageUrl());
            moveOriginalToTrash(image.getSourceFile());
            log.info("Admin {} deleted gallery picture {} ({}); original moved to trash if present",
                    actor.getUsername(), slug, title);
        }
    }

    private void requireAdmin(User actor) {
        if (actor == null || !actor.isAdmin()) {
            throw new ForbiddenException("只有管理员可以管理图库");
        }
    }

    private String nextSlug() {
        for (int attempt = 0; attempt < 12; attempt++) {
            String candidate = "upload-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
            if (!imageRepository.existsBySlug(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Unable to allocate a unique gallery slug");
    }

    private String cloudSourceName(String sanitizedOriginal, String slug) {
        String extension = extensionOf(sanitizedOriginal);
        String stem = stripExtension(sanitizedOriginal);
        String suffix = slug.substring(slug.length() - 6);
        int maxStem = Math.max(1, MAX_ORIGINAL_NAME_LENGTH - extension.length() - suffix.length() - 1);
        return truncate(stem, maxStem) + "-" + suffix + extension;
    }

    private String contentTypeForFormat(String format) {
        return switch (format.toUpperCase(Locale.ROOT)) {
            case "PNG" -> "image/png";
            case "GIF" -> "image/gif";
            case "WEBP" -> "image/webp";
            default -> "image/jpeg";
        };
    }

    private String uniqueSourceName(Path sourceDir, String sanitizedOriginal, String slug) {
        String candidate = sanitizedOriginal;
        if (!Files.exists(sourceDir.resolve(candidate))) {
            return candidate;
        }
        String extension = extensionOf(sanitizedOriginal);
        String stem = stripExtension(sanitizedOriginal);
        String suffix = slug.substring(slug.length() - 6);
        candidate = stem + "-" + suffix + extension;
        int counter = 2;
        while (Files.exists(sourceDir.resolve(candidate))) {
            candidate = stem + "-" + suffix + "-" + counter + extension;
            counter++;
        }
        return candidate;
    }

    private void moveOriginalToTrash(String sourceFile) {
        if (sourceFile == null || sourceFile.isBlank()) {
            return;
        }
        String filename = sourceFile.replace('\\', '/');
        int slash = filename.lastIndexOf('/');
        if (slash >= 0) {
            filename = filename.substring(slash + 1);
        }
        if (filename.isBlank() || filename.equals(".") || filename.equals("..")) {
            return;
        }
        try {
            Path source = sourceRoot().resolve(filename).normalize();
            if (!source.startsWith(sourceRoot()) || !Files.isRegularFile(source)) {
                return;
            }
            Path trashRoot = storage.trashDir().toAbsolutePath().normalize();
            Path batch = trashRoot.resolve(Instant.now().toEpochMilli() + "-"
                    + UUID.randomUUID().toString().substring(0, 8));
            Files.createDirectories(batch);
            Path target = batch.resolve(filename).normalize();
            if (!target.startsWith(batch)) {
                return;
            }
            try {
                Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException moveError) {
                // Source and trash can live on different volumes; fall back to copy + delete.
                Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
                Files.deleteIfExists(source);
            }
        } catch (IOException exception) {
            log.warn("Unable to move deleted gallery original {} to trash", sourceFile, exception);
        }
    }

    private void deleteLocalAsset(String url) {
        if (url == null || !url.startsWith("/gallery/")) {
            return;
        }
        String relative = url.substring("/gallery/".length());
        if (relative.isBlank() || relative.startsWith("/") || relative.contains("..") || relative.contains("\\")) {
            return;
        }
        try {
            Path root = publicRoot();
            Path target = root.resolve(relative).normalize();
            if (target.startsWith(root)) {
                Files.deleteIfExists(target);
            }
        } catch (IOException exception) {
            log.warn("Unable to delete gallery derivative {}", url, exception);
        }
    }

    private Path sourceRoot() {
        return storage.sourceDir().toAbsolutePath().normalize();
    }

    private Path publicRoot() {
        return storage.publicDir().toAbsolutePath().normalize();
    }

    private String sanitizeFilename(String originalFilename) {
        String name = originalFilename == null ? "" : originalFilename;
        name = name.replace('\\', '/');
        int slash = name.lastIndexOf('/');
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        // Control characters and Windows-illegal file name characters become "_".
        name = name.replaceAll("[\\p{Cntrl}<>:\"/\\\\|?*]", "_").trim();
        while (name.startsWith(".")) {
            name = name.substring(1);
        }
        if (name.isBlank()) {
            name = "image";
        }
        if (name.length() > MAX_ORIGINAL_NAME_LENGTH) {
            String ext = extensionOf(name);
            String stem = stripExtension(name);
            int keep = Math.max(1, MAX_ORIGINAL_NAME_LENGTH - ext.length());
            name = truncate(stem, keep) + ext;
        }
        return name;
    }

    private String humanTitle(String stem, String prefix, boolean hasId) {
        if (hasId && prefix != null && !prefix.isBlank()) {
            return prefix.trim();
        }
        if (hasId) {
            return "无题";
        }
        String text = stem == null ? "" : stem.trim();
        if (text.isEmpty()) {
            return "无题";
        }
        if (DIGITS_ONLY.matcher(text).matches()) {
            return "无题";
        }
        if (HEX_NAME.matcher(text).matches()) {
            return "无题";
        }
        if (text.startsWith("img-") && text.matches(".*[0-9a-f]{24}.*")) {
            return "无题";
        }
        return text;
    }

    private String stripExtension(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot > 0 ? filename.substring(0, dot) : filename;
    }

    private String extensionOf(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot > 0 ? filename.substring(dot) : "";
    }

    private String truncate(String value, int max) {
        if (value.length() <= max) {
            return value;
        }
        int end = max;
        if (end > 0 && Character.isHighSurrogate(value.charAt(end - 1))) {
            end--;
        }
        return value.substring(0, end);
    }

    private String orientation(int width, int height) {
        if (width == height) {
            return "square";
        }
        return width > height ? "landscape" : "portrait";
    }

    private String formatLabel(String format) {
        return switch (format.toUpperCase(Locale.ROOT)) {
            case "JPEG" -> "JPEG";
            case "PNG" -> "PNG";
            case "GIF" -> "GIF";
            case "WEBP" -> "WebP";
            default -> format;
        };
    }

    private String sizeText(long bytes) {
        if (bytes >= 1024L * 1024L) {
            return String.format(Locale.ROOT, "%.1f MB", bytes / 1024.0 / 1024.0);
        }
        return Math.max(1L, Math.round(bytes / 1024.0)) + " KB";
    }
}
