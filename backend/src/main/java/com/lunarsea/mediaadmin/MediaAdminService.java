package com.lunarsea.mediaadmin;

import com.lunarsea.account.entity.User;
import com.lunarsea.common.exception.BadRequestException;
import com.lunarsea.common.exception.ConflictException;
import com.lunarsea.common.exception.ForbiddenException;
import com.lunarsea.common.exception.PayloadTooLargeException;
import com.lunarsea.content.entity.Genre;
import com.lunarsea.content.entity.Work;
import com.lunarsea.content.entity.WorkStatus;
import com.lunarsea.content.entity.WorkType;
import com.lunarsea.content.repository.GenreRepository;
import com.lunarsea.content.repository.WorkRepository;
import com.lunarsea.mediaadmin.MediaTranscoder.MediaInfo;
import com.lunarsea.mediaadmin.dto.AdminNovelResult;
import com.lunarsea.mediaadmin.dto.AdminVideoRequest;
import com.lunarsea.mediaadmin.dto.AdminVideoResult;
import com.lunarsea.playback.config.MediaProperties;
import com.lunarsea.playback.entity.Episode;
import com.lunarsea.playback.entity.EpisodeSubtitle;
import com.lunarsea.playback.entity.EpisodeVideo;
import com.lunarsea.playback.repository.EpisodeRepository;
import com.lunarsea.playback.repository.EpisodeSubtitleRepository;
import com.lunarsea.playback.repository.EpisodeVideoRepository;
import com.lunarsea.reading.entity.Book;
import com.lunarsea.reading.repository.BookRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Administrator-facing resource importing for video works (movie / tv / anime)
 * and novels.
 *
 * <p>Video sources stay untouched on their local drives. The service scans a
 * file/folder, remuxes each complete video into a browser-friendly MP4 under
 * the media root, creates cover/thumbnail images, copies and converts external
 * subtitles and finally writes the work/episode/video/subtitle rows. Novels are
 * uploaded and handed to the existing import_novels.py pipeline, which already
 * supports EPUB / TXT / AZW3 / PDF, covers and in-book illustrations.</p>
 */
@Service
public class MediaAdminService {

    private static final Logger log = LoggerFactory.getLogger(MediaAdminService.class);
    private static final Set<String> VIDEO_TYPES = Set.of("movie", "tv", "anime");
    private static final Set<String> NOVEL_EXTENSIONS = Set.of(".epub", ".txt", ".azw3", ".pdf");
    private static final long MAX_NOVEL_BYTES = 120L * 1024 * 1024;
    private static final long MAX_SUBTITLE_BYTES = 20L * 1024 * 1024;
    private static final int MAX_SUBPROCESS_OUTPUT_BYTES = 2 * 1024 * 1024;
    private static final long SUBPROCESS_TIMEOUT_MINUTES = 30;
    private static final Pattern SXXEYY = Pattern.compile("(?i)[Ss](\\d{1,2})[\\s._-]*[Ee][Pp]?(\\d{1,3})");
    private static final Pattern EPISODE_ONLY = Pattern.compile("(?i)(?:^|[^a-z0-9])(?:EP|E)[\\s._-]?(\\d{1,3})(?:[^0-9]|$)");
    private static final Pattern CHINESE_EPISODE = Pattern.compile("第\\s*(\\d{1,4})\\s*[集话話期]");
    private static final Pattern SLUG_PATTERN = Pattern.compile("^[a-z0-9][a-z0-9-]{1,158}$");

    private final MediaTranscoder transcoder;
    private final MediaAdminProperties adminProperties;
    private final MediaProperties mediaProperties;
    private final WorkRepository workRepository;
    private final GenreRepository genreRepository;
    private final EpisodeRepository episodeRepository;
    private final EpisodeVideoRepository videoRepository;
    private final EpisodeSubtitleRepository subtitleRepository;
    private final BookRepository bookRepository;
    private final TransactionTemplate transactionTemplate;

    public MediaAdminService(
            MediaTranscoder transcoder,
            MediaAdminProperties adminProperties,
            MediaProperties mediaProperties,
            WorkRepository workRepository,
            GenreRepository genreRepository,
            EpisodeRepository episodeRepository,
            EpisodeVideoRepository videoRepository,
            EpisodeSubtitleRepository subtitleRepository,
            BookRepository bookRepository,
            TransactionTemplate transactionTemplate
    ) {
        this.transcoder = transcoder;
        this.adminProperties = adminProperties;
        this.mediaProperties = mediaProperties;
        this.workRepository = workRepository;
        this.genreRepository = genreRepository;
        this.episodeRepository = episodeRepository;
        this.videoRepository = videoRepository;
        this.subtitleRepository = subtitleRepository;
        this.bookRepository = bookRepository;
        this.transactionTemplate = transactionTemplate;
    }

    public AdminVideoResult addVideo(User actor, AdminVideoRequest request) {
        requireAdmin(actor);
        if (request == null) {
            throw new BadRequestException("请填写资源信息");
        }
        String type = lower(request.type());
        if (!VIDEO_TYPES.contains(type)) {
            throw new BadRequestException("资源类型必须是 movie、tv 或 anime");
        }
        String title = requiredText(request.title(), 200, "标题");
        String summary = text(request.summary());
        if (summary.isEmpty()) {
            summary = "来自本地媒体库的" + typeLabel(type) + "资源《" + title + "》。";
        }
        String sourceRaw = text(request.sourcePath());
        if (sourceRaw.isEmpty()) {
            throw new BadRequestException("请填写本机视频文件或文件夹路径");
        }
        Path source;
        try {
            source = Path.of(sourceRaw).toAbsolutePath().normalize();
        } catch (RuntimeException exception) {
            throw new BadRequestException("本机路径格式不正确");
        }
        if (!Files.exists(source)) {
            throw new BadRequestException("找不到填写的本机路径：" + sourceRaw);
        }
        ensureAllowedVideoRoot(source);
        boolean movie = type.equals("movie");
        List<VideoEntry> entries = discoverVideos(source, movie);
        if (entries.isEmpty()) {
            throw new BadRequestException(movie
                    ? "没有找到可用的视频文件（支持 MKV / MP4 / MOV / WebM 等）"
                    : "没有找到完整的剧集视频文件（未完成的 .qkdownloading 文件会被忽略）");
        }
        List<String> warnings = new ArrayList<>();
        long incompleteCount = countIncompleteDownloads(source);
        if (incompleteCount > 0) {
            warnings.add("已忽略 " + incompleteCount + " 个未完成下载文件（.qkdownloading）");
        }

        String requestedSlug = text(request.slug());
        String slug = requestedSlug.isEmpty() ? generatedSlug(type, title) : requestedSlug.toLowerCase(Locale.ROOT);
        if (!SLUG_PATTERN.matcher(slug).matches()) {
            throw new BadRequestException("slug 只能包含小写字母、数字和连字符，长度 2–159");
        }
        if (workRepository.existsBySlug(slug)) {
            throw new ConflictException("这个作品的 slug 已存在：" + slug);
        }
        WorkType workType = WorkType.fromSlug(type).orElseThrow(() -> new BadRequestException("不支持的资源类型"));
        WorkStatus status = parseStatus(request.status(), movie ? WorkStatus.COMPLETED : WorkStatus.ONGOING);
        BigDecimal rating = request.rating() == null ? BigDecimal.ZERO : request.rating();
        if (rating.compareTo(BigDecimal.ZERO) < 0 || rating.compareTo(BigDecimal.TEN) > 0) {
            throw new BadRequestException("评分需在 0 到 10 之间");
        }
        rating = rating.setScale(1, RoundingMode.HALF_UP);
        Integer releaseYear = request.releaseYear();
        if (releaseYear != null && (releaseYear < 1800 || releaseYear > 2200)) {
            throw new BadRequestException("年份超出合理范围");
        }

        Set<Genre> genres = new LinkedHashSet<>();
        if (request.genres() != null) {
            for (String rawGenre : request.genres()) {
                String genreSlug = lower(rawGenre);
                if (genreSlug.isEmpty()) {
                    continue;
                }
                Genre genre = genreRepository.findBySlug(genreSlug)
                        .orElseThrow(() -> new BadRequestException("不存在的题材：" + rawGenre));
                genres.add(genre);
            }
        }

        Path mediaRoot = mediaProperties.root().toAbsolutePath().normalize();
        Path workDir = mediaRoot.resolve("library").resolve(type).resolve(slug);
        Path coverPath = mediaRoot.resolve("covers").resolve(slug + ".jpg");
        Path subtitleDir = mediaRoot.resolve("subtitles").resolve(slug);
        Path thumbnailDir = mediaRoot.resolve("thumbnails").resolve(slug);
        List<PreparedEpisode> prepared = new ArrayList<>();
        boolean[] coverReady = {false};

        try {
            for (VideoEntry entry : entries) {
                MediaInfo info = transcoder.probe(entry.path());
                Path target = workDir.resolve(fileStem(entry)).resolve("video.mp4");
                String relativeVideo = relativePath(mediaRoot, target);
                String episodeTitle = movie ? title : episodeTitle(entry, entries);
                String videoTitle = movie ? title : title + " · " + episodeTitle;
                transcoder.remux(entry.path(), target, info, videoTitle);
                long videoFileSize = Files.size(target);

                boolean thumbnailReady = false;
                try {
                    transcoder.extractThumbnail(entry.path(), info.durationSeconds(),
                            thumbnailDir.resolve(fileStem(entry) + ".jpg"), false);
                    thumbnailReady = true;
                } catch (RuntimeException exception) {
                    warnings.add("第 " + entry.episode() + " 集缩略图生成失败：" + shortMessage(exception));
                }
                if (!coverReady[0]) {
                    try {
                        transcoder.extractThumbnail(entry.path(), info.durationSeconds(), coverPath, true);
                        coverReady[0] = true;
                    } catch (RuntimeException exception) {
                        warnings.add("封面生成失败：" + shortMessage(exception));
                    }
                }
                List<SubtitleSpec> subtitleSpecs = discoverSubtitles(entry.path(), movie);
                List<PreparedSubtitle> subtitles = new ArrayList<>();
                int subtitleOrder = 0;
                Set<String> languages = new LinkedHashSet<>();
                for (SubtitleSpec spec : subtitleSpecs) {
                    if (!languages.add(spec.language())) {
                        continue;
                    }
                    String extension = extension(spec.source().getFileName().toString());
                    String format = extension.substring(1).toLowerCase(Locale.ROOT);
                    if (!Set.of("srt", "ass", "ssa", "vtt").contains(format)) {
                        continue;
                    }
                    if (Files.size(spec.source()) > MAX_SUBTITLE_BYTES) {
                        warnings.add("已跳过过大的字幕文件：" + spec.source().getFileName());
                        continue;
                    }
                    String normalized = readSubtitleText(Files.readAllBytes(spec.source()));
                    Path targetSubtitle = subtitleDir.resolve(fileStem(entry) + "." + spec.language() + "." + format);
                    Files.createDirectories(targetSubtitle.getParent());
                    Files.writeString(targetSubtitle, normalized, StandardCharsets.UTF_8,
                            StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
                    subtitles.add(new PreparedSubtitle(spec.label(), spec.language(), format,
                            relativePath(mediaRoot, targetSubtitle), Files.size(targetSubtitle),
                            subtitleOrder == 0, subtitleOrder));
                    subtitleOrder++;
                }
                String thumbnailKey = thumbnailReady ? relativePath(mediaRoot, thumbnailDir.resolve(fileStem(entry) + ".jpg")) : null;
                prepared.add(new PreparedEpisode(entry, info, relativeVideo, videoFileSize, episodeTitle,
                        thumbnailReady, thumbnailKey, subtitles));
            }
            int totalSeconds = 0;
            for (PreparedEpisode episode : prepared) {
                totalSeconds += episode.info().durationSeconds();
            }
            Map<String, Object> metadata = metadataMap(request.metadata());
            if (movie) {
                metadata.put("runtimeMinutes", Math.max(1, (int) Math.round(totalSeconds / 60.0)));
            } else {
                metadata.put("episodes", prepared.size());
                metadata.put("episodeMinutes", Math.max(1, (int) Math.round(totalSeconds / 60.0 / prepared.size())));
            }

            final String finalSummary = summary;
            final BigDecimal finalRating = rating;
            final Integer finalReleaseYear = releaseYear;
            int[] counts = transactionTemplate.execute(txStatus -> {
                if (workRepository.existsBySlug(slug)) {
                    throw new ConflictException("这个作品的 slug 已存在：" + slug);
                }
                Work work = new Work(
                        slug,
                        workType,
                        title,
                        blankToNull(request.originalTitle(), 300, "原名"),
                        blankToNull(request.tagline(), 300, "标语"),
                        finalSummary,
                        coverReady[0] ? "/api/v1/playback/work-cover/" + slug : null,
                        finalReleaseYear,
                        status,
                        finalRating,
                        0,
                        blankToNull(request.creator(), 120, "主创"),
                        blankToNull(request.region(), 64, "地区"),
                        metadata,
                        false
                );
                work.setGenres(genres);
                if (coverReady[0]) {
                    work.setCoverKey(relativePath(mediaRoot, coverPath));
                }
                workRepository.saveAndFlush(work);

                int videoCount = 0;
                int subtitleCount = 0;
                for (PreparedEpisode episode : prepared) {
                    String thumbnailUrl = episode.thumbnailReady()
                            ? "/api/v1/playback/episodes/" + slug + "/" + episode.entry().season() + "/"
                            + episode.entry().episode() + "/thumbnail"
                            : null;
                    Episode newEpisode = new Episode(
                            work.getId(),
                            episode.entry().season(),
                            episode.entry().episode(),
                            episode.title(),
                            episode.info().durationSeconds(),
                            thumbnailUrl
                    );
                    newEpisode.setThumbnailKey(episode.thumbnailKey());
                    Episode savedEpisode = episodeRepository.save(newEpisode);
                    episodeRepository.flush();
                    String label = videoLabel(episode.info());
                    EpisodeVideo videoRow = new EpisodeVideo(
                            savedEpisode.getId(),
                            label,
                            episode.relativeVideoPath(),
                            "video/mp4",
                            episode.info().width(),
                            episode.info().height(),
                            episode.info().videoCodec(),
                            episode.info().audioCodec(),
                            true,
                            0
                    );
                    videoRow.setFileSize(episode.videoFileSize());
                    videoRepository.save(videoRow);
                    videoCount++;
                    for (PreparedSubtitle subtitle : episode.subtitles()) {
                        EpisodeSubtitle subtitleRow = new EpisodeSubtitle(
                                savedEpisode.getId(),
                                subtitle.label(),
                                subtitle.language(),
                                subtitle.relativePath(),
                                subtitle.format(),
                                subtitle.defaultTrack(),
                                subtitle.sortOrder()
                        );
                        subtitleRow.setFileSize(subtitle.fileSize());
                        subtitleRepository.save(subtitleRow);
                        subtitleCount++;
                    }
                }
                videoRepository.flush();
                subtitleRepository.flush();
                return new int[]{videoCount, subtitleCount};
            });
            int videoCount = counts == null ? 0 : counts[0];
            int subtitleCount = counts == null ? 0 : counts[1];
            log.info("Admin {} imported {} work '{}' ({}): {} episode(s), {} subtitle(s)",
                    actor.getUsername(), type, slug, title, prepared.size(), subtitleCount);
            return new AdminVideoResult(slug, title, type, prepared.size(), videoCount, subtitleCount,
                    List.copyOf(warnings));
        } catch (BadRequestException | ConflictException exception) {
            deleteQuietly(workDir);
            deleteQuietly(coverPath);
            deleteQuietly(subtitleDir);
            deleteQuietly(thumbnailDir);
            throw exception;
        } catch (IOException exception) {
            deleteQuietly(workDir);
            deleteQuietly(coverPath);
            deleteQuietly(subtitleDir);
            deleteQuietly(thumbnailDir);
            throw new IllegalStateException("写入媒体文件失败，请检查媒体目录权限和磁盘空间", exception);
        } catch (RuntimeException exception) {
            deleteQuietly(workDir);
            deleteQuietly(coverPath);
            deleteQuietly(subtitleDir);
            deleteQuietly(thumbnailDir);
            throw exception;
        }
    }

    public AdminNovelResult addNovel(User actor, MultipartFile file) {
        requireAdmin(actor);
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("请选择要添加的小说文件（EPUB / TXT / AZW3 / PDF）");
        }
        if (file.getSize() > MAX_NOVEL_BYTES) {
            throw new PayloadTooLargeException("小说文件不能超过 120MB");
        }
        String filename = sanitizeFilename(file.getOriginalFilename());
        String extension = extension(filename);
        if (!NOVEL_EXTENSIONS.contains(extension)) {
            throw new BadRequestException("仅支持 EPUB、TXT、AZW3、PDF 格式的小说文件");
        }
        Path python = adminProperties.pythonExecutable();
        Path script = adminProperties.scriptsDir() == null ? null : adminProperties.scriptsDir().resolve("import_novels.py");
        if (python == null || !Files.isRegularFile(python) || script == null || !Files.isRegularFile(script)) {
            throw new IllegalStateException("未找到小说导入器，请检查 NOVEL_PYTHON、NOVEL_PYTHONPATH 与 APP_SCRIPTS_DIR 配置");
        }
        Path mediaRoot = mediaProperties.root().toAbsolutePath().normalize();
        Path uploadDir = mediaRoot.resolve("novel-uploads").resolve(UUID.randomUUID().toString());
        Path reportFile = uploadDir.resolve("report.json");
        try {
            Files.createDirectories(uploadDir);
            Path uploaded = uploadDir.resolve(filename);
            try (InputStream input = file.getInputStream()) {
                Files.copy(input, uploaded, StandardCopyOption.REPLACE_EXISTING);
            }
            List<String> command = List.of(
                    python.toString(),
                    script.toString(),
                    "--source", uploadDir.toString(),
                    "--match", filename,
                    "--media-root", mediaRoot.toString(),
                    "--report", reportFile.toString()
            );
            ProcessBuilder builder = new ProcessBuilder(command);
            builder.directory(adminProperties.scriptsDir().toFile());
            builder.redirectErrorStream(true);
            Map<String, String> environment = builder.environment();
            String previousPythonPath = environment.get("PYTHONPATH");
            String pythonPath = adminProperties.pythonPath() == null ? "" : adminProperties.pythonPath().toString();
            environment.put("PYTHONPATH", previousPythonPath == null || previousPythonPath.isBlank()
                    ? pythonPath : pythonPath + java.io.File.pathSeparator + previousPythonPath);
            if (adminProperties.novelDsn() != null && !adminProperties.novelDsn().isBlank()) {
                environment.put("NOVEL_DSN", adminProperties.novelDsn());
            }
            environment.put("PYTHONIOENCODING", "utf-8");
            environment.put("PYTHONUTF8", "1");
            Process process = builder.start();
            String output = readBoundedOutput(process);
            boolean finished = process.waitFor(SUBPROCESS_TIMEOUT_MINUTES, TimeUnit.MINUTES);
            if (!finished) {
                process.destroyForcibly();
                deleteQuietly(uploadDir);
                throw new IllegalStateException("小说导入超时，请检查文件是否过大或损坏");
            }
            int exit = process.exitValue();
            if (exit != 0 || !Files.isRegularFile(reportFile)) {
                String detail = lastUsefulLine(output);
                deleteQuietly(uploadDir);
                throw new BadRequestException("小说导入失败" + (detail.isBlank() ? "" : "：" + detail));
            }
            String report = Files.readString(reportFile, StandardCharsets.UTF_8);
            Matcher slugMatcher = Pattern.compile("\"slug\"\\s*:\\s*\"([^\"]+)\"").matcher(report);
            if (!slugMatcher.find()) {
                deleteQuietly(uploadDir);
                throw new BadRequestException("小说导入完成但没有返回书籍信息");
            }
            String slug = slugMatcher.group(1);
            Book book = bookRepository.findBySlug(slug)
                    .orElseThrow(() -> new IllegalStateException("小说导入后没有在数据库中找到对应书籍"));
            log.info("Admin {} imported novel '{}' ({}) from {}: {} chapters",
                    actor.getUsername(), book.getTitle(), slug, filename, book.getChapterCount());
            return new AdminNovelResult(book.getSlug(), book.getTitle(), book.getAuthor(),
                    book.getChapterCount(), book.getCharacterCount(), book.getReadingMinutes(), book.getSourceFormat());
        } catch (IOException exception) {
            deleteQuietly(uploadDir);
            throw new IllegalStateException("调用小说导入器失败，请检查 Python 环境与脚本依赖", exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            deleteQuietly(uploadDir);
            throw new IllegalStateException("小说导入被中断", exception);
        }
    }

    private void requireAdmin(User actor) {
        if (actor == null || !actor.isAdmin()) {
            throw new ForbiddenException("只有管理员可以管理资源");
        }
    }

    private void ensureAllowedVideoRoot(Path source) {
        List<Path> allowedRoots = adminProperties.allowedVideoRoots();
        if (allowedRoots == null || allowedRoots.isEmpty()) {
            return;
        }
        try {
            Path realSource = source.toRealPath();
            for (Path root : allowedRoots) {
                if (!Files.exists(root)) {
                    continue;
                }
                Path realRoot = root.toRealPath();
                if (realSource.startsWith(realRoot)) {
                    return;
                }
            }
        } catch (IOException exception) {
            throw new BadRequestException("无法校验本机路径权限");
        }
        throw new ForbiddenException("该路径不在允许导入的媒体目录白名单内");
    }

    private static String readBoundedOutput(Process process) throws IOException {
        try (InputStream stream = process.getInputStream()) {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int total = 0;
            int read;
            while ((read = stream.read(chunk)) != -1) {
                if (total < MAX_SUBPROCESS_OUTPUT_BYTES) {
                    int keep = Math.min(read, MAX_SUBPROCESS_OUTPUT_BYTES - total);
                    buffer.write(chunk, 0, keep);
                    total += keep;
                }
            }
            return buffer.toString(StandardCharsets.UTF_8);
        }
    }

    private Map<String, Object> metadataMap(Map<String, Object> raw) {
        Map<String, Object> metadata = new LinkedHashMap<>();
        if (raw != null) {
            for (Map.Entry<String, Object> entry : raw.entrySet()) {
                if (entry.getKey() != null && !entry.getKey().isBlank() && entry.getValue() != null) {
                    metadata.put(entry.getKey().trim(), entry.getValue());
                }
            }
        }
        return metadata;
    }

    private List<VideoEntry> discoverVideos(Path source, boolean movie) {
        if (movie) {
            if (!Files.isRegularFile(source)) {
                throw new BadRequestException("电影资源请填写单个视频文件路径（不是文件夹）");
            }
            if (!isVideo(source)) {
                throw new BadRequestException("不支持的电影文件格式，请选择 MKV、MP4、MOV、WebM 等视频文件");
            }
            return List.of(new VideoEntry(source, 1, 1));
        }
        if (!Files.isDirectory(source)) {
            throw new BadRequestException("电视剧 / 番剧资源请填写包含剧集文件的文件夹路径");
        }
        List<Path> files = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(source, 5)) {
            stream.filter(Files::isRegularFile)
                    .filter(this::isVideo)
                    .forEach(files::add);
        } catch (IOException exception) {
            throw new BadRequestException("无法读取文件夹：" + source);
        }
        files.sort(Comparator.comparing(path -> path.getFileName().toString().toLowerCase(Locale.ROOT)));
        TreeMap<String, VideoEntry> byNumber = new TreeMap<>();
        int auto = 1;
        for (Path file : files) {
            int[] mark = parseEpisode(file.getFileName().toString());
            int season = mark == null ? 1 : mark[0];
            int episode = mark == null ? auto : mark[1];
            while (mark == null && byNumber.containsKey(String.format(Locale.ROOT, "%02d-%03d", season, episode))) {
                episode = ++auto;
            }
            auto = Math.max(auto, episode + 1);
            String key = String.format(Locale.ROOT, "%02d-%03d", season, episode);
            VideoEntry candidate = new VideoEntry(file, season, episode);
            VideoEntry existing = byNumber.get(key);
            if (existing == null || candidate.bytes() > existing.bytes()) {
                byNumber.put(key, candidate);
            }
        }
        List<VideoEntry> entries = new ArrayList<>(byNumber.values());
        entries.sort(Comparator.comparingInt(VideoEntry::season).thenComparingInt(VideoEntry::episode));
        return entries;
    }

    private int[] parseEpisode(String filename) {
        Matcher matcher = SXXEYY.matcher(filename);
        if (matcher.find()) {
            int season = Integer.parseInt(matcher.group(1));
            int episode = Integer.parseInt(matcher.group(2));
            if (season > 0 && episode > 0) {
                return new int[]{season, episode};
            }
        }
        matcher = CHINESE_EPISODE.matcher(filename);
        if (matcher.find()) {
            int episode = Integer.parseInt(matcher.group(1));
            if (episode > 0) {
                return new int[]{1, episode};
            }
        }
        matcher = EPISODE_ONLY.matcher(filename);
        if (matcher.find()) {
            int episode = Integer.parseInt(matcher.group(1));
            if (episode > 0) {
                return new int[]{1, episode};
            }
        }
        return null;
    }

    private boolean isVideo(Path path) {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".qkdownloading")) {
            return false;
        }
        return MediaTranscoder.VIDEO_EXTENSIONS.contains(extension(name));
    }

    private long countIncompleteDownloads(Path source) {
        try {
            if (Files.isRegularFile(source)) {
                return 0;
            }
            try (Stream<Path> stream = Files.walk(source, 5)) {
                return stream.filter(Files::isRegularFile)
                        .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".qkdownloading"))
                        .count();
            }
        } catch (IOException exception) {
            return 0;
        }
    }

    private List<SubtitleSpec> discoverSubtitles(Path videoFile, boolean movie) {
        Path directory = videoFile.getParent();
        if (directory == null || !Files.isDirectory(directory)) {
            return List.of();
        }
        String videoStem = stripExtension(videoFile.getFileName().toString()).toLowerCase(Locale.ROOT);
        List<SubtitleSpec> specs = new ArrayList<>();
        try (Stream<Path> stream = Files.list(directory)) {
            stream.filter(Files::isRegularFile)
                    .filter(path -> MediaTranscoder.SUBTITLE_EXTENSIONS.contains(extension(path.getFileName().toString())))
                    .forEach(path -> {
                        String subtitleName = path.getFileName().toString().toLowerCase(Locale.ROOT);
                        if (!movie) {
                            String subtitleStem = stripExtension(subtitleName);
                            if (!subtitleName.startsWith(videoStem) && !videoStem.startsWith(subtitleStem)) {
                                return;
                            }
                        }
                        specs.add(classifySubtitle(path));
                    });
        } catch (IOException exception) {
            return List.of();
        }
        specs.sort(Comparator.comparingInt(SubtitleSpec::priority)
                .thenComparing(spec -> spec.source().getFileName().toString().toLowerCase(Locale.ROOT)));
        return specs;
    }

    private SubtitleSpec classifySubtitle(Path path) {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.contains("chs&eng") || name.contains("chs_eng") || name.contains("chs.eng")
                || name.contains("zh&en") || name.contains("zh-en") || name.contains("中英") || name.contains("双语")) {
            return new SubtitleSpec(path, "简英双语", "zh-en", 2);
        }
        if (name.contains(".chs") || name.contains("chs.") || name.contains("_chs") || name.contains("zh-hans")
                || name.contains("zh-cn") || name.contains("简体")) {
            return new SubtitleSpec(path, "简体中文", "zh-Hans", 0);
        }
        if (name.contains(".cht") || name.contains("cht.") || name.contains("_cht") || name.contains("zh-hant")
                || name.contains("zh-tw") || name.contains("繁體") || name.contains("繁体")) {
            return new SubtitleSpec(path, "繁体中文", "zh-Hant", 1);
        }
        if (name.contains(".eng") || name.contains("eng.") || name.contains("_eng") || name.contains(".en.")
                || name.contains("english")) {
            return new SubtitleSpec(path, "English", "en", 3);
        }
        return new SubtitleSpec(path, "原字幕", "und", 4);
    }

    private String readSubtitleText(byte[] bytes) {
        try {
            if (bytes.length >= 2 && (bytes[0] & 0xff) == 0xff && (bytes[1] & 0xff) == 0xfe) {
                return new String(bytes, 2, bytes.length - 2, StandardCharsets.UTF_16LE);
            }
            if (bytes.length >= 2 && (bytes[0] & 0xff) == 0xfe && (bytes[1] & 0xff) == 0xff) {
                return new String(bytes, 2, bytes.length - 2, StandardCharsets.UTF_16BE);
            }
            int offset = bytes.length >= 3 && (bytes[0] & 0xff) == 0xef && (bytes[1] & 0xff) == 0xbb
                    && (bytes[2] & 0xff) == 0xbf ? 3 : 0;
            try {
                return decodeStrict(bytes, offset, StandardCharsets.UTF_8);
            } catch (CharacterCodingException exception) {
                return decodeStrict(bytes, 0, Charset.forName("GB18030"));
            }
        } catch (CharacterCodingException exception) {
            throw new IllegalStateException("字幕文件编码无法识别");
        }
    }

    private String decodeStrict(byte[] bytes, int offset, Charset charset) throws CharacterCodingException {
        var decoder = charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        ByteBuffer buffer = ByteBuffer.wrap(bytes, offset, bytes.length - offset);
        CharBuffer chars = decoder.decode(buffer);
        return chars.toString();
    }

    private String episodeTitle(VideoEntry entry, List<VideoEntry> all) {
        boolean multipleSeasons = all.stream().map(VideoEntry::season).distinct().count() > 1;
        return multipleSeasons
                ? "第 " + entry.season() + " 季 · 第 " + entry.episode() + " 集"
                : "第 " + entry.episode() + " 集";
    }

    private String videoLabel(MediaInfo info) {
        String codec = "hevc".equals(info.videoCodec()) ? "HEVC"
                : "h264".equals(info.videoCodec()) ? "H.264" : info.videoCodec().toUpperCase(Locale.ROOT);
        if (info.height() >= 2160 || info.width() >= 3840) {
            return "4K " + codec;
        }
        if (info.height() >= 1080 || info.width() >= 1900) {
            return "1080P " + codec;
        }
        if (info.height() >= 720) {
            return "720P " + codec;
        }
        return info.height() + "P " + codec;
    }

    private String generatedSlug(String type, String title) {
        String normalized = Normalizer.normalize(title, Normalizer.Form.NFKD)
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (normalized.length() >= 2) {
            String candidate = type + "-" + normalized.substring(0, Math.min(90, normalized.length()));
            if (!workRepository.existsBySlug(candidate)) {
                return candidate;
            }
        }
        return type + "-local-" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    private String relativePath(Path root, Path file) {
        return root.relativize(file).toString().replace('\\', '/');
    }

    private String fileStem(VideoEntry entry) {
        return String.format(Locale.ROOT, "s%02de%02d", entry.season(), entry.episode());
    }

    private WorkStatus parseStatus(String raw, WorkStatus fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        return WorkStatus.fromSlug(raw.trim()).orElseThrow(() -> new BadRequestException("不支持的作品状态：" + raw));
    }

    private String typeLabel(String type) {
        return switch (type) {
            case "movie" -> "电影";
            case "tv" -> "电视剧";
            case "anime" -> "番剧";
            default -> "影视";
        };
    }

    private String requiredText(String raw, int max, String label) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) {
            throw new BadRequestException(label + "不能为空");
        }
        if (value.length() > max) {
            throw new BadRequestException(label + "不能超过 " + max + " 个字符");
        }
        return value;
    }

    private String blankToNull(String raw, int max, String label) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) {
            return null;
        }
        if (value.length() > max) {
            throw new BadRequestException(label + "不能超过 " + max + " 个字符");
        }
        return value;
    }

    private String text(String raw) {
        return raw == null ? "" : raw.trim();
    }

    private String lower(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }

    private String shortMessage(RuntimeException exception) {
        String message = exception.getMessage();
        return message == null ? exception.getClass().getSimpleName()
                : message.length() > 160 ? message.substring(0, 160) : message;
    }

    private String lastUsefulLine(String output) {
        if (output == null) {
            return "";
        }
        String[] lines = output.strip().split("\\R");
        for (int index = lines.length - 1; index >= 0; index--) {
            String line = lines[index].strip();
            if (line.startsWith("FAILED") || line.startsWith("错误") || line.contains("Error") || line.contains("失败")) {
                return line.length() > 240 ? line.substring(0, 240) : line;
            }
        }
        for (int index = lines.length - 1; index >= 0; index--) {
            if (!lines[index].isBlank()) {
                String line = lines[index].strip();
                return line.length() > 240 ? line.substring(0, 240) : line;
            }
        }
        return "";
    }

    private String sanitizeFilename(String originalFilename) {
        String name = originalFilename == null ? "" : originalFilename.replace('\\', '/');
        int slash = name.lastIndexOf('/');
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        name = name.replaceAll("[\\p{Cntrl}<>:\"/\\\\|?*]", "_").trim();
        while (name.startsWith(".") || name.startsWith("-")) {
            name = name.substring(1);
        }
        if (name.isBlank()) {
            name = "novel.txt";
        }
        return name;
    }

    private String stripExtension(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot > 0 ? filename.substring(0, dot) : filename;
    }

    private String extension(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot > 0 ? filename.substring(dot).toLowerCase(Locale.ROOT) : "";
    }

    private void deleteQuietly(Path path) {
        if (path == null || !Files.exists(path)) {
            return;
        }
        try (Stream<Path> stream = Files.walk(path)) {
            stream.sorted(Comparator.reverseOrder()).forEach(item -> {
                try {
                    Files.deleteIfExists(item);
                } catch (IOException ignored) {
                    // Best effort cleanup.
                }
            });
        } catch (IOException ignored) {
            // Best effort cleanup.
        }
    }

    private record VideoEntry(Path path, int season, int episode) {
        long bytes() {
            try {
                return Files.size(path);
            } catch (IOException exception) {
                return 0;
            }
        }
    }

    private record SubtitleSpec(Path source, String label, String language, int priority) {
    }

    private record PreparedSubtitle(String label, String language, String format, String relativePath,
                                    long fileSize, boolean defaultTrack, int sortOrder) {
    }

    private record PreparedEpisode(VideoEntry entry, MediaInfo info, String relativeVideoPath, long videoFileSize,
                                   String title, boolean thumbnailReady, String thumbnailKey,
                                   List<PreparedSubtitle> subtitles) {
    }
}
