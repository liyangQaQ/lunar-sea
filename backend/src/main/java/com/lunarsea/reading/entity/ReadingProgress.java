package com.lunarsea.reading.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "reading_progress")
public class ReadingProgress {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "book_id", nullable = false)
    private Long bookId;

    @Column(name = "chapter_number", nullable = false)
    private int chapterNumber;

    @Column(name = "chapter_progress", nullable = false)
    private double chapterProgress;

    @Column(name = "progress_percent", nullable = false)
    private double progressPercent;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ReadingProgress() {
        // Required by JPA.
    }

    public ReadingProgress(Long userId, Long bookId) {
        this.userId = userId;
        this.bookId = bookId;
        this.updatedAt = Instant.now();
    }

    public void update(int chapterNumber, double chapterProgress, double progressPercent) {
        this.chapterNumber = chapterNumber;
        this.chapterProgress = chapterProgress;
        this.progressPercent = progressPercent;
        this.updatedAt = Instant.now();
    }

    public Long getUserId() {
        return userId;
    }

    public Long getBookId() {
        return bookId;
    }

    public int getChapterNumber() {
        return chapterNumber;
    }

    public double getChapterProgress() {
        return chapterProgress;
    }

    public double getProgressPercent() {
        return progressPercent;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
