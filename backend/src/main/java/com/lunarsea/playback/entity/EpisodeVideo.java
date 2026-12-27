package com.lunarsea.playback.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "episode_videos")
public class EpisodeVideo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "episode_id", nullable = false)
    private Long episodeId;

    @Column(name = "label", nullable = false, length = 40)
    private String label;

    @Column(name = "file_path", nullable = false, columnDefinition = "text")
    private String filePath;

    @Column(name = "file_size")
    private Long fileSize;

    @Column(name = "etag", length = 128)
    private String etag;

    @Column(name = "mime_type", nullable = false, length = 80)
    private String mimeType;

    @Column(name = "width")
    private Integer width;

    @Column(name = "height")
    private Integer height;

    @Column(name = "video_codec", length = 20)
    private String videoCodec;

    @Column(name = "audio_codec", length = 20)
    private String audioCodec;

    @Column(name = "is_default", nullable = false)
    private boolean defaultSource;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    protected EpisodeVideo() {
        // Required by JPA.
    }

    public EpisodeVideo(
            Long episodeId,
            String label,
            String filePath,
            String mimeType,
            Integer width,
            Integer height,
            String videoCodec,
            String audioCodec,
            boolean defaultSource,
            int sortOrder
    ) {
        this.episodeId = episodeId;
        this.label = label;
        this.filePath = filePath;
        this.mimeType = mimeType;
        this.width = width;
        this.height = height;
        this.videoCodec = videoCodec;
        this.audioCodec = audioCodec;
        this.defaultSource = defaultSource;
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

    public String getFilePath() {
        return filePath;
    }

    public Long getFileSize() {
        return fileSize;
    }

    public void setFileSize(Long fileSize) {
        this.fileSize = fileSize;
    }

    public String getEtag() {
        return etag;
    }

    public void setEtag(String etag) {
        this.etag = etag;
    }

    public String getMimeType() {
        return mimeType;
    }

    public Integer getWidth() {
        return width;
    }

    public Integer getHeight() {
        return height;
    }

    public String getVideoCodec() {
        return videoCodec;
    }

    public String getAudioCodec() {
        return audioCodec;
    }

    public boolean isDefaultSource() {
        return defaultSource;
    }

    public int getSortOrder() {
        return sortOrder;
    }
}
