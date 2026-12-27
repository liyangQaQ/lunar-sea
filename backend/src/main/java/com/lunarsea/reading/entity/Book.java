package com.lunarsea.reading.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "books")
public class Book {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 180)
    private String slug;

    @Column(nullable = false, length = 400)
    private String title;

    @Column(nullable = false, length = 400)
    private String author;

    @Column(nullable = false, columnDefinition = "text")
    private String description;

    @Column(nullable = false, length = 32)
    private String category;

    @Column(name = "cover_path", length = 500)
    private String coverPath;

    @Column(name = "cover_etag", length = 128)
    private String coverEtag;

    @Column(nullable = false, length = 24)
    private String language;

    @Column(length = 240)
    private String publisher;

    @Column(name = "published_year")
    private Integer publishedYear;

    @Column(name = "source_format", nullable = false, length = 8)
    private String sourceFormat;

    @Column(name = "source_filename", nullable = false, columnDefinition = "text")
    private String sourceFilename;

    @Column(name = "source_key", length = 500)
    private String sourceKey;

    @Column(name = "chapter_count", nullable = false)
    private int chapterCount;

    @Column(name = "character_count", nullable = false)
    private int characterCount;

    @Column(name = "reading_minutes", nullable = false)
    private int readingMinutes;

    @Column(nullable = false)
    private boolean featured;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Book() {
        // Required by JPA.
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

    public String getAuthor() {
        return author;
    }

    public String getDescription() {
        return description;
    }

    public String getCategory() {
        return category;
    }

    public String getCoverPath() {
        return coverPath;
    }

    public String getLanguage() {
        return language;
    }

    public String getPublisher() {
        return publisher;
    }

    public Integer getPublishedYear() {
        return publishedYear;
    }

    public String getSourceFormat() {
        return sourceFormat;
    }

    public int getChapterCount() {
        return chapterCount;
    }

    public int getCharacterCount() {
        return characterCount;
    }

    public int getReadingMinutes() {
        return readingMinutes;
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

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
