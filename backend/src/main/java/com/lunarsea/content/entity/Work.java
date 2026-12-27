package com.lunarsea.content.entity;

import com.lunarsea.content.entity.converter.WorkStatusConverter;
import com.lunarsea.content.entity.converter.WorkTypeConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

@Entity
@Table(name = "works")
public class Work {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "slug", nullable = false, unique = true, length = 160)
    private String slug;

    @Convert(converter = WorkTypeConverter.class)
    @Column(name = "type", nullable = false, length = 16)
    private WorkType type;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "original_title", length = 300)
    private String originalTitle;

    @Column(name = "tagline", length = 300)
    private String tagline;

    @Column(name = "summary", nullable = false, columnDefinition = "text")
    private String summary;

    @Column(name = "cover_url", columnDefinition = "text")
    private String coverUrl;

    @Column(name = "cover_key", length = 500)
    private String coverKey;

    @Column(name = "release_year")
    private Integer releaseYear;

    @Convert(converter = WorkStatusConverter.class)
    @Column(name = "status", nullable = false, length = 20)
    private WorkStatus status;

    @Column(name = "rating", nullable = false, precision = 3, scale = 1)
    private BigDecimal rating;

    @Column(name = "rating_count", nullable = false)
    private Integer ratingCount;

    @Column(name = "creator", length = 120)
    private String creator;

    @Column(name = "region", length = 64)
    private String region;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "metadata", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> metadata = new LinkedHashMap<>();

    @Column(name = "featured", nullable = false)
    private boolean featured;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @ManyToMany
    @JoinTable(
            name = "work_genres",
            joinColumns = @JoinColumn(name = "work_id"),
            inverseJoinColumns = @JoinColumn(name = "genre_id")
    )
    @BatchSize(size = 50)
    private Set<Genre> genres = new LinkedHashSet<>();

    protected Work() {
        // Required by JPA.
    }

    public Work(
            String slug,
            WorkType type,
            String title,
            String originalTitle,
            String tagline,
            String summary,
            String coverUrl,
            Integer releaseYear,
            WorkStatus status,
            BigDecimal rating,
            Integer ratingCount,
            String creator,
            String region,
            Map<String, Object> metadata,
            boolean featured
    ) {
        this.slug = slug;
        this.type = type;
        this.title = title;
        this.originalTitle = originalTitle;
        this.tagline = tagline;
        this.summary = summary;
        this.coverUrl = coverUrl;
        this.releaseYear = releaseYear;
        this.status = status;
        this.rating = rating == null ? BigDecimal.ZERO : rating;
        this.ratingCount = ratingCount == null ? 0 : ratingCount;
        this.creator = creator;
        this.region = region;
        this.metadata = metadata == null ? new LinkedHashMap<>() : new LinkedHashMap<>(metadata);
        this.featured = featured;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getSlug() {
        return slug;
    }

    public WorkType getType() {
        return type;
    }

    public String getTitle() {
        return title;
    }

    public String getOriginalTitle() {
        return originalTitle;
    }

    public String getTagline() {
        return tagline;
    }

    public String getSummary() {
        return summary;
    }

    public String getCoverUrl() {
        return coverUrl;
    }

    public String getCoverKey() {
        return coverKey;
    }

    public void setCoverKey(String coverKey) {
        this.coverKey = coverKey;
    }

    public Integer getReleaseYear() {
        return releaseYear;
    }

    public WorkStatus getStatus() {
        return status;
    }

    public BigDecimal getRating() {
        return rating;
    }

    public Integer getRatingCount() {
        return ratingCount;
    }

    public String getCreator() {
        return creator;
    }

    public String getRegion() {
        return region;
    }

    public Map<String, Object> getMetadata() {
        return metadata;
    }

    public boolean isFeatured() {
        return featured;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Set<Genre> getGenres() {
        return genres;
    }

    public void setGenres(Set<Genre> genres) {
        this.genres = genres == null ? new LinkedHashSet<>() : new LinkedHashSet<>(genres);
    }
}
