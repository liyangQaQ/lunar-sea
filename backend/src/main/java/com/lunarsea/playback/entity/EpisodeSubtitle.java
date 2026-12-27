package com.lunarsea.playback.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "episode_subtitles")
public class EpisodeSubtitle {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "episode_id", nullable = false)
    private Long episodeId;

    @Column(name = "label", nullable = false, length = 40)
    private String label;

    @Column(name = "language", nullable = false, length = 16)
    private String language;

    @Column(name = "file_path", nullable = false, columnDefinition = "text")
    private String filePath;

    @Column(name = "file_size")
    private Long fileSize;

    @Column(name = "format", nullable = false, length = 8)
    private String format;

    @Column(name = "is_default", nullable = false)
    private boolean defaultTrack;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    protected EpisodeSubtitle() {
        // Required by JPA.
    }

    public EpisodeSubtitle(
            Long episodeId,
            String label,
            String language,
            String filePath,
            String format,
            boolean defaultTrack,
            int sortOrder
    ) {
        this.episodeId = episodeId;
        this.label = label;
        this.language = language;
        this.filePath = filePath;
        this.format = format;
        this.defaultTrack = defaultTrack;
        this.sortOrder = sortOrder;
    }

    public Long getId() {
        return id;
    }

    public Long getEpisodeId() {
        return episodeId;
    }

    public String getLabel() {
        return label;
    }

    public String getLanguage() {
        return language;
    }

    public String getFilePath() {
        return filePath;
    }

    public Long getFileSize() {
        return fileSize;
    }

    public void setFileSize(Long fileSize) {
        this.fileSize = fileSize;
    }

    public String getFormat() {
        return format;
    }

    public boolean isDefaultTrack() {
        return defaultTrack;
    }

    public int getSortOrder() {
        return sortOrder;
    }
}
