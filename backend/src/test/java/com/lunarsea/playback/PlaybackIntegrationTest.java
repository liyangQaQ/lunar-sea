package com.lunarsea.playback;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PlaybackIntegrationTest {

    private static final EmbeddedPostgres POSTGRES = startPostgres();
    private static final Path MEDIA_ROOT = createMediaRoot();
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final Pattern TOKEN_PATTERN = Pattern.compile("\"token\":\"([^\"]+)\"");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl("postgres", "postgres"));
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
        registry.add("app.media.root", () -> MEDIA_ROOT.toString());
    }

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private static EmbeddedPostgres startPostgres() {
        try {
            return EmbeddedPostgres.builder().start();
        } catch (IOException exception) {
            throw new UncheckedIOException("Unable to start embedded PostgreSQL", exception);
        }
    }

    private static Path createMediaRoot() {
        try {
            Path root = Files.createTempDirectory("lunar-sea-playback-media");
            Files.createDirectories(root.resolve("fixtures"));
            return root;
        } catch (IOException exception) {
            throw new UncheckedIOException("Unable to create test media directory", exception);
        }
    }

    @AfterAll
    static void shutdown() throws IOException {
        POSTGRES.close();
        if (Files.exists(MEDIA_ROOT)) {
            try (Stream<Path> paths = Files.walk(MEDIA_ROOT)) {
                paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException ignored) {
                        // Best effort cleanup of the temporary directory.
                    }
                });
            }
        }
    }

    @Test
    void playbackMetadataListsEpisodesWithoutLeakingFilePaths() throws Exception {
        long workId = workId("train-of-starlight");
        long episodeId = newEpisode(workId, 101, "测试第一话");
        jdbcTemplate.update("""
                insert into episode_videos (episode_id, label, file_path, mime_type, width, height, video_codec, audio_codec, is_default)
                values (?, '1080P HEVC', 'fixtures/metadata-only.mp4', 'video/mp4', 1920, 1080, 'hevc', 'aac', true)
                """, episodeId);
        jdbcTemplate.update("""
                insert into episode_subtitles (episode_id, label, language, file_path, format, is_default, sort_order)
                values (?, '简体中文', 'zh-Hans', 'fixtures/metadata-only.ass', 'ass', true, 0),
                       (?, '繁体中文', 'zh-Hant', 'fixtures/metadata-only.tc.ass', 'ass', false, 1)
                """, episodeId, episodeId);

        Reply reply = send("GET", "/api/v1/works/train-of-starlight/playback", null, null);
        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.body())
                .contains("\"code\":0")
                .contains("\"title\":\"测试第一话\"")
                .contains("\"label\":\"1080P HEVC\"")
                .contains("\"label\":\"简体中文\"")
                .contains("\"language\":\"zh-Hant\"");
        assertThat(reply.body()).doesNotContain("metadata-only.mp4");
    }

    @Test
    void videoStreamAnswersRangeAndFullRequests() throws Exception {
        byte[] bytes = "0123456789abcdefghijklmnopqrstuvwxyz".getBytes(StandardCharsets.UTF_8);
        Files.write(MEDIA_ROOT.resolve("fixtures/range-test.mp4"), bytes);
        long workId = workId("train-of-starlight");
        long episodeId = newEpisode(workId, 102, "Range 测试");
        long videoId = jdbcTemplate.queryForObject("""
                insert into episode_videos (episode_id, label, file_path, mime_type, is_default)
                values (?, '1080P HEVC', 'fixtures/range-test.mp4', 'video/mp4', true)
                returning id
                """, Long.class, episodeId);

        HttpResponse<byte[]> range = sendBytes("GET", "/api/v1/playback/videos/" + videoId + "/stream", "bytes=10-19");
        assertThat(range.statusCode()).isEqualTo(206);
        assertThat(range.headers().firstValue("Content-Range")).contains("bytes 10-19/36");
        assertThat(range.headers().firstValue("Accept-Ranges")).contains("bytes");
        assertThat(range.body()).isEqualTo("abcdefghij".getBytes(StandardCharsets.UTF_8));

        HttpResponse<byte[]> full = sendBytes("GET", "/api/v1/playback/videos/" + videoId + "/stream", null);
        assertThat(full.statusCode()).isEqualTo(200);
        assertThat(full.headers().firstValue("Content-Length")).contains("36");
        assertThat(full.body()).isEqualTo(bytes);

        HttpResponse<byte[]> invalid = sendBytes("GET", "/api/v1/playback/videos/" + videoId + "/stream", "bytes=100-120");
        assertThat(invalid.statusCode()).isEqualTo(416);
    }

    @Test
    void assSubtitlesAreServedAsCleanChineseWebVtt() throws Exception {
        Files.writeString(MEDIA_ROOT.resolve("fixtures/sample.ass"), """
                [Script Info]
                ScriptType: v4.00+

                [Events]
                Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
                Dialogue: 0,0:00:03.00,0:00:04.00,Top_CH,,0,0,0,,顶部注释
                Dialogue: 0,0:00:01.00,0:00:02.50,Dial_CH,,0,0,0,,{\\an8}你好，\\N世界
                Dialogue: 0,0:00:01.00,0:00:02.50,Dial_JP,,0,0,0,,こんにちは
                """, StandardCharsets.UTF_8);
        long workId = workId("train-of-starlight");
        long episodeId = newEpisode(workId, 103, "字幕测试");
        long subtitleId = jdbcTemplate.queryForObject("""
                insert into episode_subtitles (episode_id, label, language, file_path, format, is_default)
                values (?, '简体中文', 'zh-Hans', 'fixtures/sample.ass', 'ass', true)
                returning id
                """, Long.class, episodeId);

        Reply reply = sendRaw("GET", "/api/v1/playback/subtitles/" + subtitleId + "/vtt", null, null);
        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.contentType()).startsWith("text/vtt");
        assertThat(reply.body())
                .startsWith("WEBVTT")
                .contains("dialogue-0001")
                .contains("00:00:01.000 --> 00:00:02.500")
                .contains("你好，\n世界")
                .contains("top-0002")
                .contains("顶部注释")
                .doesNotContain("こんにちは");
    }

    @Test
    void progressRequiresLoginAndIsPersistedPerEpisode() throws Exception {
        long workId = workId("train-of-starlight");
        long episodeId = newEpisode(workId, 104, "进度测试");

        assertThat(send("GET", "/api/v1/account/progress/" + episodeId, null, null).status()).isEqualTo(401);

        Reply registered = send("POST", "/api/v1/auth/register", """
                {"email":"playback.user@example.com","username":"playback_user","displayName":"播放用户","password":"lunar1234"}
                """, null);
        assertThat(registered.status()).isEqualTo(200);
        String token = tokenOf(registered.body());

        Reply saved = send("PUT", "/api/v1/account/progress/" + episodeId, """
                {"positionSeconds":120,"durationSeconds":1440}
                """, token);
        assertThat(saved.status()).isEqualTo(200);
        assertThat(saved.body()).contains("\"positionSeconds\":120").contains("\"durationSeconds\":1440");

        Reply loaded = send("GET", "/api/v1/account/progress/" + episodeId, null, token);
        assertThat(loaded.status()).isEqualTo(200);
        assertThat(loaded.body()).contains("\"positionSeconds\":120");

        Reply clamped = send("PUT", "/api/v1/account/progress/" + episodeId, """
                {"positionSeconds":9999,"durationSeconds":1440}
                """, token);
        assertThat(clamped.status()).isEqualTo(200);
        assertThat(clamped.body()).contains("\"positionSeconds\":1440");
    }

    private long workId(String slug) {
        Long id = jdbcTemplate.queryForObject("select id from works where slug = ?", Long.class, slug);
        assertThat(id).isNotNull();
        return id;
    }

    private long newEpisode(long workId, int number, String title) {
        Long id = jdbcTemplate.queryForObject("""
                insert into work_episodes (work_id, episode_number, title, duration_seconds)
                values (?, ?, ?, 1440)
                returning id
                """, Long.class, workId, number, title);
        assertThat(id).isNotNull();
        return id;
    }

    private Reply send(String method, String path, String body, String token) throws Exception {
        return sendRaw(method, path, body, token);
    }

    private Reply sendRaw(String method, String path, String body, String token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri(path));
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        if (body == null) {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            builder.header("Content-Type", "application/json");
            builder.method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        }
        HttpResponse<String> response = HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        return new Reply(response.statusCode(), response.headers().firstValue("Content-Type").orElse(""), response.body());
    }

    private HttpResponse<byte[]> sendBytes(String method, String path, String range) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri(path));
        if (range != null) {
            builder.header("Range", range);
        }
        builder.method(method, HttpRequest.BodyPublishers.noBody());
        return HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private String tokenOf(String body) {
        Matcher matcher = TOKEN_PATTERN.matcher(body);
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private record Reply(int status, String contentType, String body) {
    }
}
