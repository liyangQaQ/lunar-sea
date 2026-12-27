package com.lunarsea.gallery.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "gallery_images")
public class GalleryImage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "slug", nullable = false, unique = true, length = 120)
    private String slug;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "subtitle", nullable = false, length = 240)
    private String subtitle;

    @Column(name = "description", nullable = false, columnDefinition = "text")
    private String description;

    @Column(name = "image_url", nullable = false, columnDefinition = "text")
    private String imageUrl;

    @Column(name = "thumbnail_url", nullable = false, columnDefinition = "text")
    private String thumbnailUrl;

    @Column(name = "image_key", length = 500)
    private String imageKey;

    @Column(name = "thumbnail_key", length = 500)
    private String thumbnailKey;

    @Column(name = "original_key", length = 500)
    private String originalKey;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "source_file", nullable = false, length = 255)
    private String sourceFile;

    @Column(name = "source_id", length = 32)
    private String sourceId;

    @Column(name = "source_page", nullable = false)
    private int sourcePage;

    @Column(name = "source_pages", nullable = false)
    private int sourcePages;

    @Column(name = "file_size", nullable = false)
    private long fileSize;

    @Column(name = "file_format", nullable = false, length = 16)
    private String fileFormat;

    @Column(name = "width", nullable = false)
    private int width;

    @Column(name = "height", nullable = false)
    private int height;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private GalleryCategory category;

    @Column(name = "author", nullable = false, length = 120)
    private String author;

    @Column(name = "location", nullable = false, length = 200)
    private String location;

    @Column(name = "year", nullable = false)
    private int year;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "palette", nullable = false, columnDefinition = "jsonb")
    private List<String> palette = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "tags", nullable = false, columnDefinition = "jsonb")
    private List<String> tags = new ArrayList<>();

    @Column(name = "featured", nullable = false)
    private boolean featured;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected GalleryImage() {
        // Required by JPA.
    }

    public GalleryImage(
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
            GalleryCategory category,
            String author,
            String location,
            int year,
            List<String> palette,
            List<String> tags,
            boolean featured,
            int sortOrder,
            Instant createdAt
    ) {
        this.slug = slug;
        this.title = title;
        this.subtitle = subtitle;
        this.description = description;
        this.imageUrl = imageUrl;
        this.thumbnailUrl = thumbnailUrl;
        this.sourceFile = sourceFile;
        this.sourceId = sourceId;
        this.sourcePage = sourcePage;
        this.sourcePages = sourcePages;
        this.fileSize = fileSize;
        this.fileFormat = fileFormat;
        this.width = width;
        this.height = height;
        this.category = category;
        this.author = author;
        this.location = location;
        this.year = year;
        this.palette = new ArrayList<>(palette);
        this.tags = new ArrayList<>(tags);
        this.featured = featured;
        this.sortOrder = sortOrder;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public String getSlug() {
        return slug;
    }

    public String getTitle() {
        return title;
    }

    public String getSubtitle() {
        return subtitle;
    }

    public String getDescription() {
        return description;
    }

    public String getImageUrl() {
        return imageUrl;
    }

    public String getThumbnailUrl() {
        return thumbnailUrl;
    }

    public String getImageKey() {
        return imageKey;
    }

    public void setImageKey(String imageKey) {
        this.imageKey = imageKey;
    }

    public String getThumbnailKey() {
        return thumbnailKey;
    }

    public void setThumbnailKey(String thumbnailKey) {
        this.thumbnailKey = thumbnailKey;
    }

    public String getOriginalKey() {
        return originalKey;
    }

    public void setOriginalKey(String originalKey) {
        this.originalKey = originalKey;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public String getSourceFile() {
        return sourceFile;
    }

    public String getSourceId() {
        return sourceId;
    }

    public int getSourcePage() {
        return sourcePage;
    }

    public int getSourcePages() {
        return sourcePages;
    }

    public long getFileSize() {
        return fileSize;
    }

    public String getFileFormat() {
        return fileFormat;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public GalleryCategory getCategory() {
        return category;
    }

    public String getAuthor() {
        return author;
    }

    public String getLocation() {
        return location;
    }

    public int getYear() {
        return year;
    }

    public List<String> getPalette() {
        return palette;
    }

    public List<String> getTags() {
        return tags;
    }

    public boolean isFeatured() {
        return featured;
    }

    public int getSortOrder() {
        return sortOrder;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
