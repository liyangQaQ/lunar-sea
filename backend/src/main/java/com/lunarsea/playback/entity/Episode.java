package com.lunarsea.playback.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "work_episodes")
public class Episode {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "work_id", nullable = false)
    private Long workId;

    @Column(name = "season_number", nullable = false)
    private int seasonNumber;

    @Column(name = "episode_number", nullable = false)
    private int episodeNumber;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "synopsis", nullable = false, columnDefinition = "text")
    private String synopsis;

    @Column(name = "duration_seconds")
    private Integer durationSeconds;

    @Column(name = "thumbnail_url", columnDefinition = "text")
    private String thumbnailUrl;

    @Column(name = "thumbnail_key", length = 500)
    private String thumbnailKey;

    @Column(name = "air_date")
    private LocalDate airDate;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Episode() {
        // Required by JPA.
    }

    public Episode(Long workId, int seasonNumber, int episodeNumber, String title, Integer durationSeconds, String thumbnailUrl) {
        this.workId = workId;
        this.seasonNumber = seasonNumber;
        this.episodeNumber = episodeNumber;
        this.title = title;
        this.synopsis = "";
        this.durationSeconds = durationSeconds;
        this.thumbnailUrl = thumbnailUrl;
    }

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
        if (synopsis == null) {
            synopsis = "";
        }
    }

    public Long getId() {
        return id;
    }

    public Long getWorkId() {
        return workId;
    }

    public int getSeasonNumber() {
        return seasonNumber;
    }

    public int getEpisodeNumber() {
        return episodeNumber;
    }

    public String getTitle() {
        return title;
    }

    public String getSynopsis() {
        return synopsis;
    }

    public Integer getDurationSeconds() {
        return durationSeconds;
    }

    public String getThumbnailUrl() {
        return thumbnailUrl;
    }

    public String getThumbnailKey() {
        return thumbnailKey;
    }

    public void setThumbnailKey(String thumbnailKey) {
        this.thumbnailKey = thumbnailKey;
    }

    public LocalDate getAirDate() {
        return airDate;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
