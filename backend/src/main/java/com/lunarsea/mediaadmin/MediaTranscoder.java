package com.lunarsea.mediaadmin;

import com.lunarsea.common.exception.BadRequestException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Thin wrapper around the local ffmpeg executable used for administrator
 * video imports. Source files are never modified: video streams are copied
 * (no re-encode) into faststart MP4 containers and the selected audio stream is
 * transcoded to stereo AAC for browser compatibility.
 */
@Component
public class MediaTranscoder {

    private static final Logger log = LoggerFactory.getLogger(MediaTranscoder.class);
    public static final Set<String> VIDEO_EXTENSIONS = Set.of(".mkv", ".mp4", ".m4v", ".mov", ".webm", ".ts", ".m2ts", ".avi");
    public static final Set<String> SUBTITLE_EXTENSIONS = Set.of(".srt", ".ass", ".ssa", ".vtt");
    private static final Pattern DURATION = Pattern.compile("Duration:\\s*(\\d+):(\\d+):(\\d+(?:\\.\\d+)?)");
    // ffmpeg writes the stream id like "#0:0[0x1](eng)" for MP4 or "#0:0(eng)" for MKV;
    // tolerate the optional hex id both before and after the language tag.
    private static final Pattern STREAM = Pattern.compile("Stream #0:(\\d+)(?:\\[[^\\]]+\\])?(?:\\(([^)]*)\\))?(?:\\[[^\\]]+\\])?: (Video|Audio|Subtitle): (.*)");
    private static final Pattern DIMENSIONS = Pattern.compile("(\\d{2,5})x(\\d{2,5})");

    private final MediaAdminProperties properties;

    public MediaTranscoder(MediaAdminProperties properties) {
        this.properties = properties;
    }

    public record MediaInfo(
            int durationSeconds,
            int width,
            int height,
            String videoCodec,
            int audioStreamIndex,
            String audioCodec,
            boolean copyAudio
    ) {
    }

    public boolean available() {
        return properties.ffmpeg() != null && Files.isRegularFile(properties.ffmpeg());
    }

    public MediaInfo probe(Path source) {
        requireFfmpeg();
        ProcessResult result;
        try {
            result = run(List.of(properties.ffmpeg().toString(), "-hide_banner", "-i", source.toString()));
        } catch (IOException exception) {
            throw new IllegalStateException("无法启动 ffmpeg 读取视频信息", exception);
        }
        String output = result.output();
        Matcher durationMatcher = DURATION.matcher(output);
        int duration = 0;
        if (durationMatcher.find()) {
            duration = (int) Math.round(Integer.parseInt(durationMatcher.group(1)) * 3600.0
                    + Integer.parseInt(durationMatcher.group(2)) * 60.0
                    + Double.parseDouble(durationMatcher.group(3)));
        }
        int width = 0;
        int height = 0;
        String videoCodec = null;
        int chosenAudio = -1;
        boolean chosenChinese = false;
        boolean chosenDefault = false;
        boolean chosenCopyable = false;
        int firstAudio = -1;
        for (String rawLine : output.split("\\R")) {
            String line = rawLine.strip();
            Matcher matcher = STREAM.matcher(line);
            if (!matcher.find()) {
                continue;
            }
            int index = Integer.parseInt(matcher.group(1));
            String language = matcher.group(2) == null ? "" : matcher.group(2).trim().toLowerCase(Locale.ROOT);
            String type = matcher.group(3);
            String details = matcher.group(4);
            if (type.equals("Video") && videoCodec == null) {
                String codec = details.split("[\\s,(]", 2)[0].toLowerCase(Locale.ROOT);
                videoCodec = normalizeVideoCodec(codec);
                Matcher dimensions = DIMENSIONS.matcher(details);
                if (dimensions.find()) {
                    width = Integer.parseInt(dimensions.group(1));
                    height = Integer.parseInt(dimensions.group(2));
                }
            } else if (type.equals("Audio")) {
                if (firstAudio < 0) {
                    firstAudio = index;
                }
                String rawAudioCodec = details.split("[\\s,(]", 2)[0].toLowerCase(Locale.ROOT);
                boolean copyable = rawAudioCodec.equals("aac");
                boolean chinese = language.equals("chi") || language.equals("zho") || language.equals("cmn")
                        || language.equals("yue") || language.equals("zh");
                boolean isDefault = details.toLowerCase(Locale.ROOT).contains("(default)");
                if (chosenAudio < 0
                        || (chinese && !chosenChinese)
                        || (chinese == chosenChinese && isDefault && !chosenDefault)
                        || (chinese == chosenChinese && isDefault == chosenDefault && copyable && !chosenCopyable)) {
                    chosenAudio = index;
                    chosenChinese = chinese;
                    chosenDefault = isDefault;
                    chosenCopyable = copyable;
                }
            }
        }
        if (duration <= 0 || width <= 0 || height <= 0 || videoCodec == null) {
            throw new BadRequestException("无法识别视频信息，请确认文件是完整的视频");
        }
        int audio = chosenAudio >= 0 ? chosenAudio : firstAudio;
        if (audio < 0) {
            throw new BadRequestException("视频没有可用的音轨");
        }
        boolean copyAudio = chosenAudio >= 0 && chosenCopyable;
        return new MediaInfo(duration, width, height, videoCodec, audio, "aac", copyAudio);
    }

    public void remux(Path source, Path target, MediaInfo info, String title) {
        requireFfmpeg();
        try {
            if (target.getParent() != null) {
                Files.createDirectories(target.getParent());
            }
            List<String> command = new ArrayList<>(List.of(
                    properties.ffmpeg().toString(), "-hide_banner", "-loglevel", "error", "-y",
                    "-i", source.toString(),
                    "-map", "0:v:0", "-map", "0:" + info.audioStreamIndex(),
                    "-dn", "-sn", "-map_chapters", "-1",
                    "-c:v", "copy"
            ));
            switch (info.videoCodec()) {
                case "hevc" -> command.addAll(List.of("-tag:v", "hvc1"));
                case "h264" -> command.addAll(List.of("-tag:v", "avc1"));
                default -> {
                    // Let ffmpeg pick the appropriate MP4 tag for other codecs.
                }
            }
            if (info.copyAudio()) {
                command.addAll(List.of("-c:a", "copy"));
            } else {
                command.addAll(List.of("-c:a", "aac", "-b:a", "192k", "-ac", "2"));
            }
            command.addAll(List.of(
                    "-movflags", "+faststart",
                    "-metadata", "title=" + (title == null ? "" : title),
                    target.toString()
            ));
            long started = System.currentTimeMillis();
            ProcessResult result = run(command);
            if (result.exitCode() != 0) {
                throw new IllegalStateException("视频转封装失败：" + tail(result.output()));
            }
            log.info("Remuxed {} -> {} ({} bytes) in {} ms", source.getFileName(), target.getFileName(),
                    Files.size(target), System.currentTimeMillis() - started);
        } catch (IOException exception) {
            throw new IllegalStateException("无法写入视频文件，请检查媒体目录权限和磁盘空间", exception);
        }
    }

    public void extractThumbnail(Path source, int durationSeconds, Path target, boolean poster) {
        requireFfmpeg();
        try {
            if (target.getParent() != null) {
                Files.createDirectories(target.getParent());
            }
            int seek = durationSeconds > 180
                    ? Math.max(30, Math.min(durationSeconds - 60, (int) Math.round(durationSeconds * 0.25)))
                    : Math.max(0, durationSeconds / 3);
            String filter = poster
                    ? "scale=480:720:force_original_aspect_ratio=increase,crop=480:720"
                    : "scale=640:360:force_original_aspect_ratio=decrease,pad=640:360:(ow-iw)/2:(oh-ih)/2";
            List<String> command = List.of(
                    properties.ffmpeg().toString(), "-hide_banner", "-loglevel", "error", "-y",
                    "-ss", Integer.toString(seek),
                    "-i", source.toString(),
                    "-frames:v", "1",
                    "-vf", filter,
                    "-q:v", "3",
                    target.toString()
            );
            ProcessResult result = run(command);
            if (result.exitCode() != 0 || !Files.isRegularFile(target)) {
                throw new IllegalStateException("生成封面 / 缩略图失败：" + tail(result.output()));
            }
        } catch (IOException exception) {
            throw new IllegalStateException("无法写入封面或缩略图", exception);
        }
    }

    private void requireFfmpeg() {
        if (!available()) {
            throw new IllegalStateException("未找到 ffmpeg，请通过 FFMPEG_PATH 配置本机 ffmpeg 可执行文件");
        }
    }

    private static final int MAX_OUTPUT_BYTES = 2 * 1024 * 1024;
    private static final long TIMEOUT_MINUTES = 30;

    private String normalizeVideoCodec(String raw) {
        return switch (raw.toLowerCase(Locale.ROOT)) {
            case "h264", "avc1", "avc" -> "h264";
            case "hevc", "h265", "hvc1", "hev1" -> "hevc";
            default -> raw.toLowerCase(Locale.ROOT);
        };
    }

    private ProcessResult run(List<String> command) throws IOException {
        ProcessBuilder builder = new ProcessBuilder(command);
        builder.redirectErrorStream(true);
        Process process = builder.start();
        String output;
        try (InputStream input = process.getInputStream()) {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int total = 0;
            int read;
            while ((read = input.read(chunk)) != -1) {
                if (total < MAX_OUTPUT_BYTES) {
                    int keep = Math.min(read, MAX_OUTPUT_BYTES - total);
                    buffer.write(chunk, 0, keep);
                    total += keep;
                }
            }
            output = buffer.toString(StandardCharsets.UTF_8);
        }
        try {
            if (!process.waitFor(TIMEOUT_MINUTES, TimeUnit.MINUTES)) {
                process.destroyForcibly();
                throw new IllegalStateException("ffmpeg 处理超时，已中止任务");
            }
            return new ProcessResult(process.exitValue(), output);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            throw new IllegalStateException("等待 ffmpeg 处理时被中断", exception);
        }
    }

    private String tail(String output) {
        if (output == null) {
            return "";
        }
        String trimmed = output.strip();
        return trimmed.length() <= 600 ? trimmed : trimmed.substring(trimmed.length() - 600);
    }

    private record ProcessResult(int exitCode, String output) {
    }
}
