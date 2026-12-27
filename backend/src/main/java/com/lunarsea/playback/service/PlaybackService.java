package com.lunarsea.playback.service;

import com.lunarsea.common.exception.ResourceNotFoundException;
import com.lunarsea.common.storage.ObjectStorageService;
import com.lunarsea.common.storage.StorageUrlResolver;
import com.lunarsea.content.dto.WorkDetailResponse;
import com.lunarsea.content.service.ContentService;
import com.lunarsea.playback.dto.EpisodeResponse;
import com.lunarsea.playback.dto.PlaybackResponse;
import com.lunarsea.playback.dto.SubtitleTrackResponse;
import com.lunarsea.playback.dto.VideoSourceResponse;
import com.lunarsea.playback.dto.WatchProgressRequest;
import com.lunarsea.playback.dto.WatchProgressResponse;
import com.lunarsea.playback.entity.Episode;
import com.lunarsea.playback.entity.EpisodeSubtitle;
import com.lunarsea.playback.entity.EpisodeVideo;
import com.lunarsea.playback.entity.WatchProgress;
import com.lunarsea.playback.repository.EpisodeRepository;
import com.lunarsea.playback.repository.EpisodeSubtitleRepository;
import com.lunarsea.playback.repository.EpisodeVideoRepository;
import com.lunarsea.playback.repository.WatchProgressRepository;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRange;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class PlaybackService {

    private final ContentService contentService;
    private final EpisodeRepository episodeRepository;
    private final EpisodeVideoRepository videoRepository;
    private final EpisodeSubtitleRepository subtitleRepository;
    private final WatchProgressRepository progressRepository;
    private final MediaStorage mediaStorage;
    private final SubtitleConverter subtitleConverter;
    private final StorageUrlResolver storageUrlResolver;
    private final ObjectStorageService objectStorageService;

    public PlaybackService(
            ContentService contentService,
            EpisodeRepository episodeRepository,
            EpisodeVideoRepository videoRepository,
            EpisodeSubtitleRepository subtitleRepository,
            WatchProgressRepository progressRepository,
            MediaStorage mediaStorage,
            SubtitleConverter subtitleConverter,
            StorageUrlResolver storageUrlResolver,
            ObjectStorageService objectStorageService
    ) {
        this.contentService = contentService;
        this.episodeRepository = episodeRepository;
        this.videoRepository = videoRepository;
        this.subtitleRepository = subtitleRepository;
        this.progressRepository = progressRepository;
        this.mediaStorage = mediaStorage;
        this.subtitleConverter = subtitleConverter;
        this.storageUrlResolver = storageUrlResolver;
        this.objectStorageService = objectStorageService;
    }

    public PlaybackResponse getPlayback(String slug) {
        WorkDetailResponse work = contentService.getBySlug(slug);
        List<Episode> episodes = episodeRepository
                .findByWorkIdOrderBySeasonNumberAscEpisodeNumberAsc(work.id());
        if (episodes.isEmpty()) {
            throw new ResourceNotFoundException("这部作品暂时没有可播放的片源");
        }
        List<Long> episodeIds = episodes.stream().map(Episode::getId).toList();
        Map<Long, List<EpisodeVideo>> videos = videoRepository
                .findByEpisodeIdInOrderBySortOrderAscIdAsc(episodeIds)
                .stream()
                .collect(Collectors.groupingBy(EpisodeVideo::getEpisodeId, LinkedHashMap::new, Collectors.toList()));
        Map<Long, List<EpisodeSubtitle>> subtitles = subtitleRepository
                .findByEpisodeIdInOrderBySortOrderAscIdAsc(episodeIds)
                .stream()
                .collect(Collectors.groupingBy(EpisodeSubtitle::getEpisodeId, LinkedHashMap::new, Collectors.toList()));

        List<EpisodeResponse> responses = episodes.stream()
                .map(episode -> new EpisodeResponse(
                        episode.getId(),
                        episode.getSeasonNumber(),
                        episode.getEpisodeNumber(),
                        episode.getTitle(),
                        episode.getSynopsis(),
                        episode.getDurationSeconds(),
                        storageUrlResolver.resolvePublicUrl(episode.getThumbnailKey(), episode.getThumbnailUrl()),
                        episode.getAirDate(),
                        videos.getOrDefault(episode.getId(), List.of())
                                .stream()
                                .map(video -> new VideoSourceResponse(
                                        video.getId(),
                                        video.getLabel(),
                                        video.getWidth(),
                                        video.getHeight(),
                                        video.getVideoCodec(),
                                        video.getAudioCodec(),
                                        video.isDefaultSource(),
                                        video.getMimeType(),
                                        resolveVideoStreamUrl(video)))
                                .toList(),
                        subtitles.getOrDefault(episode.getId(), List.of())
                                .stream()
                                .map(subtitle -> new SubtitleTrackResponse(
                                        subtitle.getId(),
                                        subtitle.getLabel(),
                                        subtitle.getLanguage(),
                                        subtitle.isDefaultTrack()))
                                .toList()))
                .toList();
        return new PlaybackResponse(work, responses);
    }

    private String resolveVideoStreamUrl(EpisodeVideo video) {
        String cloudUrl = storageUrlResolver.resolvePublicUrl(video.getFilePath(), null);
        if (cloudUrl != null) {
            return cloudUrl;
        }
        String filePath = video.getFilePath();
        if (filePath != null && filePath.toLowerCase(Locale.ROOT).endsWith(".m3u8")) {
            return "/api/v1/playback/videos/" + video.getId() + "/hls/index.m3u8";
        }
        return null;
    }

    public ResponseEntity<byte[]> getHlsAsset(Long videoId, String fileName) {
        if (fileName == null || !fileName.matches("^[A-Za-z0-9._-]+\\.(m3u8|ts|m4s|mp4)$")) {
            throw new ResourceNotFoundException("没有找到这个视频切片");
        }
        EpisodeVideo video = videoRepository.findById(videoId)
                .orElseThrow(() -> new ResourceNotFoundException("没有找到这个视频源"));
        String filePath = video.getFilePath();
        if (filePath == null || !filePath.toLowerCase(Locale.ROOT).endsWith(".m3u8")) {
            throw new ResourceNotFoundException("该片源不是 HLS 切片格式");
        }
        String normalized = filePath.replace('\\', '/');
        int slash = normalized.lastIndexOf('/');
        String relativeAsset = (slash >= 0 ? normalized.substring(0, slash + 1) : "") + fileName;
        String cloudUrl = storageUrlResolver.resolvePublicUrl(relativeAsset, null);
        if (cloudUrl != null) {
            return ResponseEntity.status(HttpStatus.FOUND)
                    .location(URI.create(cloudUrl))
                    .build();
        }
        Path path = mediaStorage.resolveExisting(relativeAsset);
        MediaType contentType = fileName.endsWith(".m3u8")
                ? MediaType.parseMediaType("application/vnd.apple.mpegurl")
                : MediaType.parseMediaType("video/mp2t");
        String cacheControl = fileName.endsWith(".m3u8")
                ? "public, max-age=300"
                : "public, max-age=31536000, immutable";
        try {
            return ResponseEntity.ok()
                    .contentType(contentType)
                    .header(HttpHeaders.CACHE_CONTROL, cacheControl)
                    .body(Files.readAllBytes(path));
        } catch (IOException exception) {
            throw new ResourceNotFoundException("没有找到这个视频切片");
        }
    }

    public ResponseEntity<StreamingResponseBody> streamVideo(Long videoId, HttpHeaders requestHeaders) {
        EpisodeVideo video = videoRepository.findById(videoId)
                .orElseThrow(() -> new ResourceNotFoundException("没有找到这个视频源"));
        String cloudUrl = storageUrlResolver.resolvePublicUrl(video.getFilePath(), null);
        if (cloudUrl != null) {
            return ResponseEntity.status(HttpStatus.FOUND)
                    .location(URI.create(cloudUrl))
                    .build();
        }
        Path path = mediaStorage.resolveExisting(video.getFilePath());
        long length;
        try {
            length = Files.size(path);
        } catch (IOException exception) {
            throw new ResourceNotFoundException("视频文件不存在");
        }
        MediaType mediaType = parseMediaType(video.getMimeType());

        List<HttpRange> ranges;
        try {
            ranges = requestHeaders.getRange();
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.status(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE)
                    .header(HttpHeaders.CONTENT_RANGE, "bytes */" + length)
                    .build();
        }
        if (ranges.isEmpty()) {
            return ResponseEntity.ok()
                    .contentType(mediaType)
                    .contentLength(length)
                    .header(HttpHeaders.ACCEPT_RANGES, "bytes")
                    .body(streamFile(path, 0, length));
        }

        HttpRange range = ranges.get(0);
        long start;
        long end;
        try {
            start = range.getRangeStart(length);
            end = range.getRangeEnd(length);
        } catch (IllegalArgumentException exception) {
            start = length;
            end = length - 1;
        }
        if (start >= length || end < start) {
            return ResponseEntity.status(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE)
                    .header(HttpHeaders.CONTENT_RANGE, "bytes */" + length)
                    .build();
        }
        long count = end - start + 1;
        return ResponseEntity.status(HttpStatus.PARTIAL_CONTENT)
                .contentType(mediaType)
                .contentLength(count)
                .header(HttpHeaders.ACCEPT_RANGES, "bytes")
                .header(HttpHeaders.CONTENT_RANGE, "bytes " + start + "-" + end + "/" + length)
                .body(streamFile(path, start, count));
    }

    private static StreamingResponseBody streamFile(Path path, long start, long count) {
        return outputStream -> {
            try (FileChannel channel = FileChannel.open(path, StandardOpenOption.READ);
                 InputStream input = Channels.newInputStream(channel)) {
                channel.position(start);
                copy(input, outputStream, count);
                outputStream.flush();
            }
        };
    }

    private static void copy(InputStream input, OutputStream output, long count) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        long remaining = count;
        while (remaining > 0) {
            int read = input.read(buffer, 0, (int) Math.min(buffer.length, remaining));
            if (read < 0) {
                break;
            }
            output.write(buffer, 0, read);
            remaining -= read;
        }
    }

    public ResponseEntity<String> getSubtitle(Long subtitleId) {
        EpisodeSubtitle subtitle = subtitleRepository.findById(subtitleId)
                .orElseThrow(() -> new ResourceNotFoundException("没有找到这条字幕"));
        String source;
        if (objectStorageService.isCloudEnabled()) {
            source = objectStorageService.getObjectBytes(subtitle.getFilePath())
                    .map(bytes -> new String(bytes, StandardCharsets.UTF_8))
                    .orElseGet(() -> mediaStorage.readUtf8(mediaStorage.resolveExisting(subtitle.getFilePath())));
        } else {
            Path path = mediaStorage.resolveExisting(subtitle.getFilePath());
            source = mediaStorage.readUtf8(path);
        }
        String webVtt = subtitleConverter.toWebVtt(subtitle.getFormat(), source);
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "vtt", StandardCharsets.UTF_8))
                .header(HttpHeaders.CACHE_CONTROL, "private, max-age=600")
                .body(webVtt);
    }

    /**
     * Cover art generated for works imported by an administrator. Covers live
     * below MEDIA_ROOT/covers/{slug}.jpg; existing seeded works keep using
     * their static /posters URLs and never hit this endpoint.
     */
    public ResponseEntity<byte[]> getWorkCover(String rawSlug) {
        WorkDetailResponse work = contentService.getBySlug(rawSlug);
        String key = "covers/" + work.slug() + ".jpg";
        String cloudUrl = storageUrlResolver.resolvePublicUrl(key, null);
        if (cloudUrl != null) {
            return ResponseEntity.status(HttpStatus.FOUND)
                    .location(URI.create(cloudUrl))
                    .build();
        }
        Path path = mediaStorage.resolveExisting(key);
        try {
            return ResponseEntity.ok()
                    .contentType(MediaType.IMAGE_JPEG)
                    .header(HttpHeaders.CACHE_CONTROL, "public, max-age=604800")
                    .body(Files.readAllBytes(path));
        } catch (IOException exception) {
            throw new ResourceNotFoundException("没有找到这张封面");
        }
    }

    /**
     * Episode thumbnails generated for imported works live below
     * MEDIA_ROOT/thumbnails/{slug}/sXXeYY.jpg. The episode row must exist so
     * arbitrary paths cannot be requested.
     */
    public ResponseEntity<byte[]> getEpisodeThumbnail(String rawSlug, int seasonNumber, int episodeNumber) {
        WorkDetailResponse work = contentService.getBySlug(rawSlug);
        episodeRepository.findByWorkIdAndSeasonNumberAndEpisodeNumber(work.id(), seasonNumber, episodeNumber)
                .orElseThrow(() -> new ResourceNotFoundException("没有找到这一集"));
        String fileName = String.format(Locale.ROOT, "s%02de%02d.jpg", seasonNumber, episodeNumber);
        String key = "thumbnails/" + work.slug() + "/" + fileName;
        String cloudUrl = storageUrlResolver.resolvePublicUrl(key, null);
        if (cloudUrl != null) {
            return ResponseEntity.status(HttpStatus.FOUND)
                    .location(URI.create(cloudUrl))
                    .build();
        }
        Path path = mediaStorage.resolveExisting(key);
        try {
            return ResponseEntity.ok()
                    .contentType(MediaType.IMAGE_JPEG)
                    .header(HttpHeaders.CACHE_CONTROL, "public, max-age=604800")
                    .body(Files.readAllBytes(path));
        } catch (IOException exception) {
            throw new ResourceNotFoundException("没有找到这一集缩略图");
        }
    }

    public WatchProgressResponse getProgress(Long userId, Long episodeId) {
        requireEpisode(episodeId);
        return progressRepository.findByUserIdAndEpisodeId(userId, episodeId)
                .map(this::toProgressResponse)
                .orElse(null);
    }

    @Transactional
    public WatchProgressResponse saveProgress(Long userId, Long episodeId, WatchProgressRequest request) {
        Episode episode = requireEpisode(episodeId);
        int duration = request.durationSeconds() > 0
                ? request.durationSeconds()
                : (episode.getDurationSeconds() == null ? 0 : episode.getDurationSeconds());
        int position = Math.max(0, Math.min(request.positionSeconds(), duration));
        WatchProgress progress = progressRepository.findByUserIdAndEpisodeId(userId, episodeId)
                .orElseGet(() -> new WatchProgress(userId, episodeId));
        progress.update(position, duration);
        return toProgressResponse(progressRepository.save(progress));
    }

    private Episode requireEpisode(Long episodeId) {
        return episodeRepository.findById(episodeId)
                .orElseThrow(() -> new ResourceNotFoundException("没有找到这一集"));
    }

    private WatchProgressResponse toProgressResponse(WatchProgress progress) {
        return new WatchProgressResponse(
                progress.getEpisodeId(),
                progress.getPositionSeconds(),
                progress.getDurationSeconds(),
                progress.getUpdatedAt()
        );
    }

    private static MediaType parseMediaType(String raw) {
        try {
            return MediaType.parseMediaType(raw == null ? "video/mp4" : raw);
        } catch (RuntimeException exception) {
            return MediaType.parseMediaType("video/mp4");
        }
    }
}
