package com.lunarsea.playback.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "watch_progress")
public class WatchProgress {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "episode_id", nullable = false)
    private Long episodeId;

    @Column(name = "position_seconds", nullable = false)
    private int positionSeconds;

    @Column(name = "duration_seconds", nullable = false)
    private int durationSeconds;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected WatchProgress() {
        // Required by JPA.
    }

    public WatchProgress(Long userId, Long episodeId) {
        this.userId = userId;
        this.episodeId = episodeId;
    }

    public void update(int positionSeconds, int durationSeconds) {
        this.positionSeconds = positionSeconds;
        this.durationSeconds = durationSeconds;
    }

    @PrePersist
    @PreUpdate
    void touch() {
        updatedAt = Instant.now();
    }

    public Long getUserId() {
        return userId;
    }

    public Long getEpisodeId() {
        return episodeId;
    }

    public int getPositionSeconds() {
        return positionSeconds;
    }

    public int getDurationSeconds() {
        return durationSeconds;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
